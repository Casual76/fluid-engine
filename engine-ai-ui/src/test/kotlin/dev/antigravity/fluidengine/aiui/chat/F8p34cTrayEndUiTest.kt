@file:Suppress("DEPRECATION") // Verifica gli import precedenti a F8.113.

package dev.antigravity.fluidengine.aiui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.fluidComposerTrayScroll
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.34c · Le due estremità della fila che scorre fino al bordo (`fluidComposerTrayScroll`), con gli allegati veri
 * ([FluidComposerAttachment]), da ferma: **quello che si vede sta a 16 dp dalla finestra della fila**, all'inizio e alla
 * fine. Una foto tiene 16 dp vuoti dalla parte della sua X (a destra; da destra a sinistra, a sinistra) per il bersaglio:
 * alla fine della fila quel vuoto entra nel margine, e non si somma (sul Tab S9 si vedevano 32 dp). Un file, o un
 * elemento qualsiasi dopo la foto, non cambia: 16 dp dal suo bordo. Sui pixel, nelle scene vere: `F8p34cTrayEndsTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class F8p34cTrayEndUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var scroll: ScrollState
  private val items = mutableStateListOf<String>()

  /** Una fila larga 300 dp con [names]: «Foto …» sono foto 3:2, gli altri file; con [after] un tasto da 48 dp in fondo. */
  private fun tray(names: List<String>, direction: LayoutDirection = LayoutDirection.Ltr, after: Boolean = false) {
    items.clear()
    items.addAll(names)
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
          scroll = rememberScrollState()
          Box(Modifier.width(300.dp)) {
            Row(Modifier.testTag("fila").fluidComposerTrayScroll(scroll), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              items.forEach { name ->
                val photo = name.startsWith("Foto")
                FluidComposerAttachment(
                  name, onRemove = {},
                  style = if (photo) FluidComposerAttachmentStyle.Photo else FluidComposerAttachmentStyle.File,
                  aspectRatio = if (photo) 1.5f else null,
                ) { Box(Modifier.fillMaxSize().background(Color(0xFF2050A0))) }
              }
              if (after) Box(Modifier.size(48.dp).testTag("altro"))
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private val density: Float get() = compose.activity.resources.displayMetrics.density
  private fun dp(px: Float) = px / density

  private fun window(): Rect = compose.onNodeWithTag("fila").fetchSemanticsNode().boundsInWindow

  /** Quello che si vede di un allegato: il riquadro che si chiama [name] (non la sua X, «Togli …»). */
  private fun seen(name: String): Rect =
    compose.onAllNodes(hasContentDescription(name)).fetchSemanticsNodes()
      .single { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(name) }.boundsInWindow

  /** Ferma la fila all'inizio ([end] falso) o alla fine. */
  private fun rest(end: Boolean) {
    compose.runOnUiThread { scroll.dispatchRawDelta(if (end) 1e6f else -1e6f) }
    compose.waitForIdle()
    assertTrue("la fila scorre (${scroll.maxValue} px)", scroll.maxValue > 0)
    assertEquals(if (end) scroll.maxValue else 0, scroll.value)
  }

  @Test fun theOldNamesReferToTheTypesInEngineUi() {
    val style: dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle = FluidComposerAttachmentStyle.Photo
    assertEquals(dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle.Photo, style)
    assertTrue(FluidComposerAttachmentDefaults === dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentDefaults)
  }

  @Test fun theLastPhotoRestsSixteenDpFromTheEnd() {
    tray(listOf("Foto 1", "Documento 2", "Foto 3"))
    rest(end = false)
    val start = dp(seen("Foto 1").left - window().left)
    rest(end = true)
    val end = dp(window().right - seen("Foto 3").right)
    println("F8.34c · da sinistra a destra: all'inizio $start dp, alla fine $end dp (corsa ${dp(scroll.maxValue.toFloat())} dp)")
    assertEquals("all'inizio la prima foto a 16 dp dalla finestra", 16f, start, 0.5f)
    assertEquals("alla fine l'ultima foto a 16 dp dalla finestra, non 32", 16f, end, 0.5f)
  }

  @Test fun rightToLeftTheLastPhotoRestsSixteenDpFromTheLeftEnd() {
    tray(listOf("Foto 1", "Documento 2", "Foto 3"), LayoutDirection.Rtl)
    rest(end = false)
    val start = dp(window().right - seen("Foto 1").right)
    rest(end = true)
    val end = dp(seen("Foto 3").left - window().left)
    println("F8.34c · da destra a sinistra: all'inizio $start dp, alla fine $end dp")
    assertEquals("da destra a sinistra, all'inizio la prima foto a 16 dp dal bordo destro", 16f, start, 0.5f)
    assertEquals("da destra a sinistra, alla fine l'ultima foto a 16 dp dal bordo sinistro, non 32", 16f, end, 0.5f)
  }

  @Test fun aFileLastStillRestsSixteenDpFromTheEnd() {
    tray(listOf("Foto 1", "Foto 3", "Documento 2"))
    rest(end = true)
    assertEquals("un file per ultimo a 16 dp dalla fine", 16f, dp(window().right - seen("Documento 2").right), 0.5f)
  }

  @Test fun somethingAfterThePhotoKeepsItsSixteenDp() {
    tray(listOf("Foto 1", "Documento 2", "Foto 3"), after = true)
    rest(end = true)
    val other = compose.onNodeWithTag("altro").fetchSemanticsNode().boundsInWindow
    assertEquals("un elemento dopo la foto a 16 dp dalla fine", 16f, dp(window().right - other.right), 0.5f)
    // E la foto prima di lui ha accanto il suo vuoto e lo spazio fra gli elementi (16 + 6 dp): niente di stretto.
    assertEquals(22f, dp(other.left - seen("Foto 3").right), 0.5f)
  }

  @Test fun aPhotoJustAddedComesIntoViewSixteenDpFromTheEnd() {
    tray(listOf("Foto 1", "Documento 2"))
    compose.runOnUiThread { scroll.dispatchRawDelta(-1e6f) }
    compose.waitForIdle()
    compose.runOnUiThread { items += "Foto 3" }
    compose.waitForIdle()
    val end = dp(window().right - seen("Foto 3").right)
    println("F8.34c · la foto appena aggiunta: $end dp dalla fine (scorrimento ${scroll.value} di ${scroll.maxValue})")
    assertEquals("la foto appena aggiunta si porta in vista a 16 dp dalla fine", 16f, end, 0.5f)
  }
}
