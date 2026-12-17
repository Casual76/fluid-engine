@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.FluidGlassAppearance
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassAppearance
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * AA-2 · Col velo di leggibilità ogni voce del menu sta ad almeno 4,5:1: anche «Elimina», i sottotitoli, il gallone, la
 * spunta, l'icona a inizio riga e la voce sotto il dito. Una voce spenta resta al 38% del suo colore, come ogni comando spento.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AA2MenuVeilRolesTest : R39TabletGlass() {
  private enum class Photo { White, Black, Grey, Half, Video }
  private enum class Look { Light, Dark, Amoled, DarkViewer }

  private val menu = FluidMorphMenuState()
  private var photo by mutableStateOf(Photo.White)
  private var look by mutableStateOf(Look.Light)
  private var tick by mutableIntStateOf(0)
  private val failures = mutableListOf<String>()

  /** L'aspetto di un vetro che contiene il menu e ha già scelto il lato opposto a quello del tema (AA-4). */
  private var around by mutableStateOf<FluidGlassAppearance?>(null)

  /** Etichetta e quanti segni ha a destra: icona, spunta, gallone. */
  private val items = listOf(
    FluidContextAction("Condividi", icon = FluidIcons.Star, subtitle = "A chi vuoi",
      leading = FluidContextLeading.Icon(FluidIcons.Star)) {},
    FluidContextAction("Preferiti", icon = FluidIcons.Star, selected = true) {},
    FluidContextAction("Ordina", icon = FluidIcons.Star, subtitle = "Per data",
      children = listOf(FluidContextAction("Nome") {})) {},
    FluidContextAction("Rinomina", icon = FluidIcons.Star, enabled = false) {},
    FluidContextAction("Elimina", icon = FluidIcons.Star, destructive = true, subtitle = "Per sempre") {},
  )
  private val marks = mapOf("Condividi" to 1, "Preferiti" to 2, "Ordina" to 2, "Rinomina" to 1, "Elimina" to 1)

  private fun DrawScope.picture() {
    when (photo) {
      Photo.White -> drawRect(Color.White)
      Photo.Black -> drawRect(Color.Black)
      Photo.Grey -> drawRect(Color(0xFF808080))
      Photo.Half -> {
        drawRect(Color.Black)
        drawRect(Color.White, size = Size(size.width / 2, size.height))
      }
      Photo.Video -> {
        val bars = listOf(Color.White, Color.Yellow, Color.Cyan, Color.Green, Color.Magenta, Color.Red, Color.Blue, Color.Black)
        val bar = size.width / 24
        repeat(24) { i -> drawRect(bars[(i + tick) % bars.size], Offset(i * bar, 0f), Size(bar + 1, size.height)) }
      }
    }
  }

  private fun scene() {
    compose.setContent {
      val mode = when (look) { Look.Dark -> ThemeMode.DARK; Look.Amoled -> ThemeMode.AMOLED; else -> ThemeMode.LIGHT }
      FluidTheme(settings = EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).drawBehind { picture() })
          MaterialTheme(colorScheme = if (look == Look.DarkViewer) darkColorScheme() else MaterialTheme.colorScheme) {
            CompositionLocalProvider(LocalFluidGlassAppearance provides around) {
              FluidMorphMenuHost(menu, backdrop, legibilityVeil = true)
            }
          }
        }
      }
    }
    frames(8)
  }

  private fun open(mode: Look, frame: Photo) {
    compose.runOnUiThread { look = mode; photo = frame }
    settle()
    compose.runOnUiThread { menu.open(Rect(width * .5f - 100, 0f, width * .5f + 100, 48f), "Titolo", null, items) }
    settle()
  }

  private fun measure() {
    scene()
    for (mode in Look.entries) for (frame in Photo.entries) {
      open(mode, frame)
      if (frame == Photo.Video) repeat(6) { compose.runOnUiThread { tick++ }; frames(3) }
      val image = shot("ruoli-$mode-$frame")
      check(image, "$mode $frame")
      image.recycle()
      // Il dito fermo su ogni voce: la goccia è sotto la scritta.
      for (label in listOf("Condividi", "Elimina")) {
        val at = row(label)
        compose.runOnUiThread { menu.selection.panelDown(at.center) }
        frames(60)
        val held = shot("ruoli-$mode-$frame-premuta-$label")
        check(held, "$mode $frame premuta", only = label)
        held.recycle()
        compose.runOnUiThread { menu.selection.panelCancel() }
        frames(40)
      }
      compose.runOnUiThread { menu.dismiss() }
      settle()
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  private fun node(text: String) = R39MG24MorphMenuBench.allNodes(compose)
    .single { it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == text }

  private fun row(text: String): Rect = node(text).boundsInWindow

  private fun letters(text: String): Rect {
    val node = node(text)
    val layouts = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
    val b = node.boundsInWindow
    return Rect(b.left, b.top, b.left + layouts.single().getLineRight(0), b.bottom)
  }

  private fun check(image: Bitmap, tag: String, only: String? = null) {
    val line = StringBuilder("AA2 $tag:")
    for (item in items) {
      if (only != null && item.label != only) continue
      val label = row(item.label)
      val whole = item.subtitle?.let { row(it) }?.let { Rect(label.left, label.top, label.right, it.bottom) } ?: label
      val parts = mutableListOf(item.label to letters(item.label))
      item.subtitle?.let { parts += it to letters(it) }
      if (item.leading != null) parts += "segno" to Rect(label.left - 34 * density, whole.center.y - 11 * density,
        label.left - 12 * density, whole.center.y + 11 * density)
      repeat(marks.getValue(item.label)) { i ->
        // L'ultimo segno finisce a 16 dp dal bordo del pannello.
        val left = menu.placement!!.current.frame.right - (16 + 22 + 34 * (marks.getValue(item.label) - 1 - i)) * density
        parts += "icona${i + 1}" to Rect(left, whole.center.y - 11 * density, left + 22 * density, whole.center.y + 11 * density)
      }
      for ((name, region) in parts) {
        val ratio = R39GlassLegibilityBench.markContrast(image, region)
        line.append(" ${item.label}/$name=%.2f".format(ratio))
        if (item.enabled && ratio < 4.5f) failures += "$tag ${item.label}/$name %.2f".format(ratio)
        // Spenta: attenuata, ma c'è (il 38% del suo colore, la tabella dei comandi spenti).
        if (!item.enabled && ratio !in 1.3f..4.5f) failures += "$tag ${item.label}/$name spenta %.2f".format(ratio)
      }
    }
    println(line)
    assertEquals("serve il vetro liquido", true, menu.physics.liquidBody)
  }

  @Test @Config(qualifiers = PortraitS9) fun verticale() = measure()

  /** AA-4 · Dentro un vetro che ha girato contro il tema il velo segue l'inchiostro delle voci, non quel vetro. */
  @Test @Config(qualifiers = PortraitS9) fun dentroUnVetroDellAltroLato() {
    scene()
    for ((mode, frame) in listOf(Look.Light to Photo.Black, Look.Dark to Photo.White)) {
      val dark = mode == Look.Light
      compose.runOnUiThread { around = null }
      open(mode, frame)
      val alone = shot("ruoli-$mode-da-solo")
      compose.runOnUiThread { menu.dismiss() }
      settle()
      compose.runOnUiThread {
        around = FluidGlassAppearance(isDark = dark, darkness = if (dark) 1f else 0f, backdropLuminance = .5f, isMeasured = true)
      }
      open(mode, frame)
      val image = shot("ruoli-$mode-dentro-un-vetro")
      check(image, "$mode dentro un vetro")
      // Il contrasto da solo non basta: le voci si adattano anche alla pellicola sbagliata. Il menu dev'essere lo stesso.
      val panel = menu.placement!!.current.frame
      var off = 0
      for (x in panel.left.toInt() + 1 until panel.right.toInt() step 3) for (y in panel.top.toInt() + 1 until panel.bottom.toInt() step 3) {
        val a = alone.getPixel(x, y)
        val b = image.getPixel(x, y)
        for (shift in listOf(0, 8, 16)) off = maxOf(off, abs((a shr shift and 255) - (b shr shift and 255)))
      }
      println("AA2 $mode dentro un vetro: distanza dal menu da solo $off")
      if (off > 2) failures += "$mode: dentro un vetro il menu cambia di $off livelli"
      alone.recycle()
      image.recycle()
      compose.runOnUiThread { menu.dismiss() }
      settle()
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }
}
