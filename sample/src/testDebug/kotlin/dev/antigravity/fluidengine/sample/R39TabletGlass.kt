@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule

internal const val PortraitS9 = "it-rIT-w753dp-h1205dp-port-340dpi"
internal const val LandscapeS9 = "it-rIT-w1205dp-h753dp-land-340dpi"

/** Il Tab S9 di Archive. Vetro e PixelCopy come in MG-24, con il fondale dentro la registrazione. */
abstract class R39TabletGlass {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  protected val window get() = compose.activity.window
  protected val density get() = compose.activity.resources.displayMetrics.density
  protected open val width get() = if (compose.activity.resources.configuration.screenWidthDp > 1000) 2560 else 1600
  protected open val height get() = if (width == 1600) 2560 else 1600
  private var warmUp = true
  private var shaders = emptyList<String>()

  @Before fun startGlass() {
    warmUp = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    shaders = R39MG24MorphMenuBench.installSmallBodies()
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
    compose.mainClock.autoAdvance = false
    compose.runOnUiThread {
      compose.activity.enableEdgeToEdge()
      window.setLayout(width, height)
    }
  }

  @After fun stopGlass() {
    R39MG24MorphMenuBench.removeSmallBodies(shaders)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = warmUp
  }

  protected fun frames(n: Int) = R39MG24MorphMenuBench.frames(n, compose)

  // Il primo disegno registra il fondale. Lasciamo leggere la sonda e finire il cambio di lato.
  protected fun settle() {
    for (n in listOf(6, 70, 114)) {
      frames(n)
      R39GlassLegibilityBench.capture(window).recycle()
    }
  }

  protected fun checkRest(failures: MutableList<String>) {
    frames(16)
    R39GlassLegibilityBench.capture(window).recycle()
    val enabled = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.enabled = true
    try {
      val captures = FluidGlassDiagnostics.totalCaptures
      val exports = FluidGlassDiagnostics.totalExports
      repeat(2) {
        frames(4)
        R39GlassLegibilityBench.capture(window).recycle()
      }
      val newCaptures = FluidGlassDiagnostics.totalCaptures - captures
      val newExports = FluidGlassDiagnostics.totalExports - exports
      println("a riposo: catture=$newCaptures registrazioni=$newExports")
      if (newCaptures != 0L || newExports != 0L) failures += "a riposo: catture=$newCaptures registrazioni=$newExports"
    } finally {
      FluidGlassDiagnostics.enabled = enabled
    }
  }

  protected fun shot(name: String): Bitmap {
    val result = R39GlassLegibilityBench.capture(window, File("build/reports/r39-aa"), "$name-$width")
    assertEquals(340, compose.activity.resources.displayMetrics.densityDpi)
    assertEquals(width, result.width)
    assertEquals(height, result.height)
    return result
  }
}
