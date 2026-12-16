@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Archive, E-175. Due menu sullo stesso fotogramma, con sei e sette voci. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39E175MorphMenuGlassTest : R39TabletGlass() {
  @Test @Config(qualifiers = PortraitS9) fun verticale() = measure()
  @Test @Config(qualifiers = LandscapeS9) fun orizzontale() = measure()

  private enum class Photo { Video, Horizontal, Vertical, White, Black }

  private enum class Look { Light, Dark, DarkViewer }

  private val menus = listOf(FluidMorphMenuState(), FluidMorphMenuState())
  private val labels = listOf("Condividi", "Modifica", "Preferiti", "Rinomina", "Sposta", "Informazioni", "Esporta")
  private var photo by mutableStateOf(Photo.White)
  private var look by mutableStateOf(Look.Light)
  private var veil by mutableStateOf(false)

  private fun DrawScope.picture() {
    drawRect(Color.Black)
    when (photo) {
      Photo.Video -> {
        val bars = listOf(Color.White, Color.Yellow, Color.Cyan, Color.Green, Color.Magenta, Color.Red, Color.Blue)
        val bar = size.width / (2 * bars.size)
        repeat(2 * bars.size) { i ->
          drawRect(bars[i % bars.size], Offset(i * bar, 680f), Size(bar + 1, 1200f))
        }
      }
      Photo.Horizontal -> for (menu in menus) {
        val panel = checkNotNull(menu.placement).current.frame
        drawRect(Color.White, Offset(panel.left - 80, panel.center.y), Size(panel.width + 160, size.height))
        drawRect(Color.Magenta, Offset(panel.left - 80, panel.center.y - 36), Size(panel.width + 160, 72f))
      }
      Photo.Vertical -> for (menu in menus) {
        val panel = checkNotNull(menu.placement).current.frame
        drawRect(Color.White, Offset(panel.center.x, 0f), Size(panel.width, size.height))
        drawRect(Color.Cyan, Offset(panel.center.x - 36, 0f), Size(72f, size.height))
      }
      Photo.White -> drawRect(Color.White)
      Photo.Black -> Unit
    }
  }

  private fun measure() {
    compose.setContent {
      val theme = if (look == Look.Dark) ThemeMode.DARK else ThemeMode.LIGHT
      FluidTheme(settings = EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).drawBehind { picture() })
          // L'app chiara può dare solo al visore una tavolozza Material scura.
          val colors = if (look == Look.DarkViewer) darkColorScheme() else MaterialTheme.colorScheme
          MaterialTheme(colorScheme = colors) {
            for (menu in menus) FluidMorphMenuHost(menu, backdrop, legibilityVeil = veil)
          }
        }
      }
    }
    frames(8)
    compose.runOnUiThread {
      menus.forEachIndexed { index, menu ->
        val x = width * (0.25f + 0.5f * index)
        val items = labels.take(6 + index).mapIndexed { i, label ->
          FluidContextAction(label, icon = FluidIcons.Star, startsSection = i == 3) {}
        }
        menu.open(Rect(x - 100, 0f, x + 100, 48f), "Titolo", null, items)
      }
    }
    // Il menu nasce normale e già misurato. Il visore accende il velo senza richiuderlo.
    settle()
    menus.forEachIndexed { index, menu ->
      assertTrue("serve il vetro liquido", menu.physics.liquidBody)
      val panel = checkNotNull(menu.placement).current.frame
      assertEquals("larghezza", 530f, panel.width, 10f)
      assertEquals("sovrapposizione al video", 50f + index * 100f, panel.bottom - 680f, 10f)
    }
    val failures = mutableListOf<String>()
    // Controllo senza velo. Sul bianco uniforme, in chiaro, l'inchiostro scuro si legge già.
    val white = shot("menu-bianco-normale")
    checkRows(white, "senza velo, bianco", failures)
    white.recycle()
    for (mode in Look.entries) {
      for (frame in Photo.entries) {
        compose.runOnUiThread {
          veil = true
          look = mode
          photo = frame
        }
        // Al primo disegno il fondale cambia. Misuriamo anche il primo fotogramma del cambio
        // verticale, quando la nuova lettura non ha ancora avuto il tempo di sostituire la vecchia.
        frames(2)
        val tag = "menu-$mode-$frame"
        if (frame == Photo.Vertical) {
          val first = shot("$tag-subito")
          checkRows(first, "$tag-subito", failures)
          first.recycle()
        } else {
          R39GlassLegibilityBench.capture(window).recycle()
        }
        frames(if (frame == Photo.Video) 510 else 150)
        val image = shot(tag)
        checkRows(image, tag, failures)
        image.recycle()
      }
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  private fun checkRows(image: Bitmap, tag: String, failures: MutableList<String>) {
    val rows = R39MG24MorphMenuBench.allNodes(compose).filter {
      it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text in labels
    }
    for ((i, menu) in menus.withIndex()) {
      val panel = checkNotNull(menu.placement).current.frame
      val group = rows.filter { panel.contains(it.boundsInWindow.center) }.sortedBy { it.boundsInWindow.top }
      assertEquals("$tag $panel", 6 + i, group.size)
      val measured = group.mapIndexed { row, node ->
        val text = node.boundsInWindow
        // La colonna del glifo (22 dp) segue il testo e i suoi 12 dp di spazio.
        val icon = Rect(text.right + 12 * density, text.center.y - 11 * density,
          text.right + 34 * density, text.center.y + 11 * density)
        // Il Text occupa tutto lo spazio residuo. Misurare solo le lettere evita che la metà
        // vuota della riga, sull'altra metà della foto, falsi il contrasto.
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val labelBox = Rect(text.left, text.top, text.left + layouts.single().getLineRight(0), text.bottom)
        val label = R39GlassLegibilityBench.markContrast(image, labelBox)
        val glyph = R39GlassLegibilityBench.markContrast(image, icon)
        val line = "riga ${row + 1} %.2f/%.2f".format(label, glyph)
        if (minOf(label, glyph) < 4.5f) failures += "$tag ${group.size} $line"
        line
      }
      println("$tag $panel: ${measured.joinToString()}")
    }
  }
}
