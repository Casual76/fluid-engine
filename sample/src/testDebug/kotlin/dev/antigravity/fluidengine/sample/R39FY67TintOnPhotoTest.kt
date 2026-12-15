@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-67 (Fluidify) · **Le tinte per i tasti e i pannelli sopra una foto, e la tinta sui tasti di vetro.**
 *
 * - `GlassDefaults.controlTintOnPhoto()` e `paneTintOnPhoto()`, accanto a `barTintOnPhoto()` e `floatingTintOnPhoto()`:
 *   pellicole fisse (il vetro non gira), dal lato del tema. Coi numeri: l'inchiostro del tema sopra la pellicola, sulla
 *   foto più sfavorevole (bianca per il lato scuro, nera per il chiaro), sta ad almeno **3:1** per un tasto (il segno di
 *   un controllo, WCAG 1.4.11) e **4,5:1** per un pannello (il testo, WCAG 1.4.3).
 * - `tint` su `FluidGlassIconButton` e `FluidGlassButtonGroup` arriva al vetro: sopra una foto bianca, nel tema scuro, la
 *   lente con `controlTintOnPhoto()` è molto più scura di quella di serie; senza `tint` il tasto è quello di prima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h600dp-xhdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39FY67TintOnPhotoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/r39-fy67")
  private var warmUpWas = true

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
    compose.mainClock.autoAdvance = false
    out.mkdirs()
  }

  @After fun stop() {
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

  private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
  }

  @Test fun leTinteSuFotoTengonoIlContrasto() {
    val found = HashMap<ThemeMode, Triple<GlassTint, GlassTint, Color>>()
    // I due temi uno accanto all'altro nella stessa composizione: niente cambio di stato fra due fotogrammi (con
    // l'orologio fermo il secondo tema non arrivava in tempo).
    compose.setContent {
      for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
        FluidTheme(settings = remember(mode) { EngineSettings(themeMode = mode, dynamicColorEnabled = false) }) {
          found[mode] = Triple(GlassDefaults.controlTintOnPhoto(), GlassDefaults.paneTintOnPhoto(), MaterialTheme.colorScheme.onSurface)
        }
      }
    }
    compose.mainClock.advanceTimeByFrame()
    compose.waitForIdle()
    val lines = StringBuilder()
    for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      val (control, pane, ink) = checkNotNull(found[theme]) { "tinte del tema $theme non lette" }
      // La foto che mette più in difficoltà l'inchiostro del tema: bianca sotto l'inchiostro chiaro, nera sotto lo scuro.
      val photo = if (theme == ThemeMode.DARK) Color.White else Color.Black
      val onControl = contrast(ink, control.overlay.compositeOver(photo))
      val onPane = contrast(ink, pane.overlay.compositeOver(photo))
      lines.append("$theme: tasto ${control.overlay} → ${"%.2f".format(onControl)}:1, pannello ${pane.overlay} → " +
        "${"%.2f".format(onPane)}:1 (inchiostro $ink, foto $photo)\n")
      assertEquals("$theme: la pellicola del tasto è fissa (non gira col fondo)", GlassTintMode.Fixed, control.mode)
      assertEquals("$theme: la pellicola del pannello è fissa", GlassTintMode.Fixed, pane.mode)
      assertTrue("$theme: il segno sul tasto a ${"%.2f".format(onControl)}:1 (minimo 3:1)", onControl >= 3f)
      assertTrue("$theme: il testo sul pannello a ${"%.2f".format(onPane)}:1 (minimo 4,5:1)", onPane >= 4.5f)
      assertTrue("$theme: il pannello è più fitto del tasto", pane.overlay.alpha > control.overlay.alpha)
    }
    File(out, "tinte.txt").writeText(lines.toString())
    println(lines)
  }

  private var tinted by mutableStateOf(false)
  private var lens = Rect.Zero
  private var group = Rect.Zero

  @Test fun laTintaArrivaAlVetro() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false) }) {
        val backdrop = rememberGlassBackdrop()
        val tint = if (tinted) GlassDefaults.controlTintOnPhoto() else null
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().background(Color.White).glassBackdropSource(backdrop))
          FluidGlassIconButton(
            onClick = {}, backdrop = backdrop, tint = tint,
            modifier = Modifier.offset(40.dp, 40.dp).onGloballyPositioned { lens = it.boundsInWindow() },
          ) {}
          FluidGlassButtonGroup(
            backdrop = backdrop, tint = tint,
            modifier = Modifier.offset(40.dp, 160.dp).onGloballyPositioned { group = it.boundsInWindow() },
          ) {
            // Due posti vuoti: si misura il vetro del gruppo, non quello di una voce.
            Box(Modifier.size(46.dp))
            Box(Modifier.size(46.dp))
          }
        }
      }
    }
    fun settleAndMeasure(name: String): Pair<Float, Float> {
      var left = 1_500L
      while (left > 0) {
        repeat(4) {
          Snapshot.sendApplyNotifications()
          compose.mainClock.advanceTimeByFrame()
          shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        }
        R39GlassLegibilityBench.capture(compose.activity.window).recycle()
        left -= 64
      }
      val image = R39GlassLegibilityBench.capture(compose.activity.window, out, name)
      val d = compose.activity.resources.displayMetrics.density
      fun core(r: Rect) = Rect(r.center.x - 8f * d, r.center.y - 8f * d, r.center.x + 8f * d, r.center.y + 8f * d)
      val result = R39GlassLegibilityBench.meanLuma(image, core(lens)) to
        R39GlassLegibilityBench.meanLuma(image, Rect(group.left + 8f * d, group.center.y - 4f * d, group.left + 20f * d, group.center.y + 4f * d))
      image.recycle()
      return result
    }
    val (plainLens, plainGroup) = settleAndMeasure("tasti-di-serie")
    compose.runOnUiThread { tinted = true }
    val (photoLens, photoGroup) = settleAndMeasure("tasti-su-foto")
    val line = "FY-67 · luma della lente su foto bianca, tema scuro: di serie ${"%.3f".format(plainLens)}, con " +
      "controlTintOnPhoto ${"%.3f".format(photoLens)}; del gruppo ${"%.3f".format(plainGroup)} → ${"%.3f".format(photoGroup)}"
    File(out, "lente.txt").writeText(line + "\n")
    println(line)
    assertTrue("$line: la tinta del tasto arriva al vetro", plainLens - photoLens >= 0.1f)
    assertTrue("$line: la tinta del gruppo arriva al vetro", plainGroup - photoGroup >= 0.1f)
  }
}
