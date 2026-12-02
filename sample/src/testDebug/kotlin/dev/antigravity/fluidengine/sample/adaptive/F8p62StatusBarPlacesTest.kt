package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGrid
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGridSection
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.page.FluidSegmentedPager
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
 * F8.62, secondo giro · Lo stesso difetto di E-47 in due altri posti: la testata della griglia delle foto
 * (`FluidPreviewGrid` con `title`) e la capsula di `FluidSegmentedPager` si posavano con `statusBarsPadding()`, che conta
 * solo la barra di stato non ancora consumata. Dentro `FluidAdaptiveNavigation` (che la consuma per la sua colonna e
 * rimette la pagina a finestra intera) valeva zero: la testata e la capsula salivano sotto l'ora, e con la tab bar in
 * alto finivano sotto la capsula delle schede.
 *
 * Ogni prova misura lo stesso pezzo **fuori** dalla navigazione adattiva (dove la barra di stato si conta giusta) e
 * **dentro**: col rail e col telefono deve stare alla stessa altezza, con la tab bar in alto sotto la sua fascia.
 * La barra di stato è finta (48 px, 24 dp), ridata dopo ogni cambio come in `F8p62StatusBarToolbarTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1280dp-xhdpi")
class F8p62StatusBarPlacesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var root: View
  private var adaptive by mutableStateOf(false)
  /** Il margine in alto che `FluidSegmentedPager` passa alle sue pagine, l'ultimo ricevuto. */
  private var pagePadding = 0.dp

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

  private fun statusBar() {
    compose.runOnUiThread { installFakeStatusBar(root) }
    advance(400)
  }

  private fun show(body: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        root = LocalView.current
        if (adaptive) FluidAdaptiveNavigation(items, "sfoglia", onSelect = {}) { body() } else body()
      }
    }
    advance(400)
    statusBar()
  }

  private fun top(matcher: SemanticsMatcher): Dp {
    val nodes = compose.onAllNodes(matcher, useUnmergedTree = true)
    val count = nodes.fetchSemanticsNodes().size
    assertTrue("il pezzo c'è", count > 0)
    return (0 until count).minOf { nodes[it].getBoundsInRoot().top }
  }

  /** La quota di [matcher] fuori dalla navigazione adattiva, poi dentro. */
  private fun outsideThenInside(matcher: SemanticsMatcher): Pair<Dp, Dp> {
    adaptive = false
    advance(400)
    statusBar()
    val outside = top(matcher)
    adaptive = true
    advance(600)
    statusBar()
    val inside = top(matcher)
    println("F8p62 posti: $matcher fuori $outside, dentro $inside")
    return outside to inside
  }

  /** Il margine delle pagine fuori dalla navigazione adattiva, poi dentro. */
  private fun paddingOutsideThenInside(): Pair<Dp, Dp> {
    adaptive = false
    advance(400)
    statusBar()
    val outside = pagePadding
    adaptive = true
    advance(600)
    statusBar()
    val inside = pagePadding
    println("F8p62 posti: margine delle pagine fuori $outside, dentro $inside")
    return outside to inside
  }

  private val gridTitle = hasText("Album di prova")
  private val segment = hasText("Primo")

  private val grid: @Composable () -> Unit = {
    val sections = remember { listOf(FluidPreviewGridSection("tutto", null, (1..60).toList())) }
    FluidPreviewGrid(sections = sections, itemKey = { it }, modifier = Modifier.fillMaxSize(), title = "Album di prova") { _, _ ->
      Box(Modifier.fillMaxSize().background(Color.Gray))
    }
  }

  private val pager: @Composable () -> Unit = {
    FluidSegmentedPager(segments = listOf("Primo", "Secondo")) { _, padding ->
      pagePadding = padding.calculateTopPadding()
      Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()))
    }
  }

  @Test fun `griglia delle foto, rail`() {
    show(grid)
    val (outside, inside) = outsideThenInside(gridTitle)
    assertTrue("fuori la testata sta sotto la barra di stato ($outside)", outside >= 24.dp)
    assertEquals("col rail la testata sta dove sta fuori", outside.value, inside.value, .5f)
  }

  @Test @Config(qualifiers = "w400dp-h860dp-xhdpi")
  fun `griglia delle foto, telefono`() {
    show(grid)
    val (outside, inside) = outsideThenInside(gridTitle)
    assertEquals("col telefono la testata sta dove sta fuori", outside.value, inside.value, .5f)
  }

  @Test @Config(qualifiers = "w1280dp-h800dp-xhdpi")
  fun `griglia delle foto, tab bar in alto`() {
    show(grid)
    val (outside, inside) = outsideThenInside(gridTitle)
    assertTrue("con la tab bar in alto la testata sta sotto la capsula ($outside, $inside)", inside >= outside + 56.dp)
  }

  @Test fun `pagine a segmenti, rail`() {
    show(pager)
    // Il testo dei segmenti ha anche una copia fuori schermo (la goccia): si confronta fuori con dentro, non il valore.
    val (outside, inside) = outsideThenInside(segment)
    assertEquals("col rail la capsula sta dove sta fuori", outside.value, inside.value, .5f)
    val (pageOutside, pageInside) = paddingOutsideThenInside()
    assertEquals("e le pagine cominciano dove cominciano fuori", pageOutside.value, pageInside.value, .5f)
  }

  @Test @Config(qualifiers = "w400dp-h860dp-xhdpi")
  fun `pagine a segmenti, telefono`() {
    show(pager)
    val (outside, inside) = outsideThenInside(segment)
    assertEquals("col telefono la capsula sta dove sta fuori", outside.value, inside.value, .5f)
  }

  @Test @Config(qualifiers = "w1280dp-h800dp-xhdpi")
  fun `pagine a segmenti, tab bar in alto`() {
    show(pager)
    val (outside, inside) = outsideThenInside(segment)
    assertTrue("con la tab bar in alto la capsula sta sotto la capsula delle schede ($outside, $inside)",
      inside >= outside + 56.dp)
    val (pageOutside, pageInside) = paddingOutsideThenInside()
    assertEquals("e le pagine scendono quanto la capsula", inside.value - outside.value, pageInside.value - pageOutside.value, .5f)
  }
}
