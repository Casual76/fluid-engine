package dev.antigravity.fluidengine.sample.r39

import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R39GlassLegibilityBench
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.CheckBox
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.DriveFileMove
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.FolderZip
import dev.antigravity.fluidengine.ui.fluid.icons.FormatListBulleted
import dev.antigravity.fluidengine.ui.fluid.icons.GridView
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.icons.Storage
import dev.antigravity.fluidengine.ui.fluid.icons.SwapVert
import dev.antigravity.fluidengine.ui.fluid.icons.Unarchive
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class], qualifiers = "it-rIT-w1205dp-h753dp-land-340dpi")
class R39E162MoreMenuTest : R39TransferScene() {
  private fun menu(scale: Float, scrolls: Boolean, bars: Boolean = false) {
    // Comandi di esempio nel vero «Altro» della barra. L'app decide quali mostrare e in che ordine.
    val view = if (bars) "Elenco" else "Icone"
    val actions = listOf(
      "Nuova cartella" to FluidIcons.Folder,
      "Seleziona" to FluidIcons.CheckBox,
      "Copia" to FluidIcons.ContentCopy,
      "Sposta" to FluidIcons.DriveFileMove,
      "Condividi" to FluidIcons.Share,
      "Comprimi" to FluidIcons.FolderZip,
      "Estrai" to FluidIcons.Unarchive,
      "Rinomina" to FluidIcons.Edit,
      "Informazioni" to FluidIcons.Info,
      "Preferiti" to FluidIcons.Star,
      "Icone" to FluidIcons.GridView,
      "Elenco" to FluidIcons.FormatListBulleted,
      "Nome" to FluidIcons.SwapVert,
      "Data" to FluidIcons.CalendarMonth,
      "Dimensione" to FluidIcons.Storage,
    )
    lateinit var root: View
    show(scale, glass = true) {
      root = LocalView.current
      FluidScreen(title = "Cartella", toolbar = {
        title(FluidToolbarTitleMode.Inline)
        overflow("Altro") {
          actions.forEach { (label, icon) ->
            button(label, icon, label, onClick = { calls += label }, selected = label == view)
          }
        }
      }) {}
    }
    val d = compose.density.density
    if (bars) {
      val inset = (24 * d).roundToInt()
      val insets = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, inset, 0, 0))
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, inset))
        .setVisible(WindowInsetsCompat.Type.systemBars(), true)
        .build()
      compose.runOnIdle { ViewCompat.dispatchApplyWindowInsets(root, insets) }
      advance(160)
    }
    shot().recycle()
    compose.onNode(hasContentDescription("Altro") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    repeat(7) { advance(180); shot().recycle() }
    val panel = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle) and hasAnyDescendant(hasText(actions.first().first)))
    val node = panel.fetchSemanticsNode()
    val bounds = node.boundsInWindow
    val range = node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
    val window = compose.activity.window.decorView
    val name = "$view-${window.width}x${window.height}-$scale" + if (bars) "-barre" else ""
    if (bars) assertTrue(bounds.top >= 40 * d - 1 && bounds.bottom <= window.height - 40 * d + 1)
    println("menu $name a $d: $bounds corsa=${range?.maxValue?.invoke()}")
    assertEquals(scrolls, range != null)
    val first = compose.onNode(hasText(actions.first().first) and hasClickAction()).fetchSemanticsNode()
    assertEquals("prima voce intera", first.size.height.toFloat(), first.boundsInWindow.height, 1f)
    val before = shot("menu-$name")
    if (scrolls) {
      if (bars) panel.performTouchInput { swipeUp() }
      else panel.performSemanticsAction(SemanticsActions.ScrollBy) { assertTrue(it(0f, 100000f)) }
      advance(900)
      assertEquals(range!!.maxValue(), range.value(), 0.1f)
    }
    val last = compose.onNode(hasText("Dimensione") and hasClickAction())
    val target = last.fetchSemanticsNode()
    val cell = target.boundsInWindow
    assertTrue("ultima voce $cell nel menu $bounds", cell.top >= bounds.top && cell.bottom <= bounds.bottom)
    assertTrue("bersaglio della voce: $cell", cell.height >= 48 * d - 1)
    assertEquals("ultima voce intera", target.size.height.toFloat(), cell.height, 1f)
    val end = shot("menu-$name-fondo")
    // A 3 px dal suo bordo di sopra: se la geometria del dito non segue i margini ridotti prende la voce prima.
    last.performTouchInput { click(Offset(centerX, 3f)) }
    advance(600)
    assertEquals(listOf("Dimensione"), calls)
    if (scrolls) {
      // A 3 dp dal bordo, tra il testo e l’icona, la sfumatura indica il verso ancora disponibile.
      fun change(y: Float): Float {
        val x = (bounds.right - 44 * d).roundToInt()
        fun light(image: android.graphics.Bitmap) = R39GlassLegibilityBench.luma(image.getPixel(x, y.roundToInt()))
        return (light(end) - light(before)) * 255
      }
      val top = change(bounds.top + 3 * d)
      val bottom = change(bounds.bottom - 3 * d)
      assertTrue("sfumatura in basso, poi in alto: $bottom e $top", bottom > 3 && top < -3)
    }
  }

  @Test fun tabS9OrizzontaleBastaRidurreIMarginiInterni() = menu(1f, scrolls = false)
  @Test fun tabS9OrizzontaleConBarreScorreColDito() = menu(1f, scrolls = true, bars = true)
  @Test fun tabS9OrizzontaleTestoGrande() = menu(2f, scrolls = true)

  @Test @Config(qualifiers = "it-rIT-w753dp-h1205dp-340dpi")
  fun tabS9VerticaleSenzaScorrimento() = menu(1f, scrolls = false)

  @Test @Config(qualifiers = "it-rIT-w800dp-h480dp-land-xhdpi")
  fun finestraBassa() = menu(1f, scrolls = true)
}
