@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** CV-05 · La pellicola rossa sul nero separa il corpo (rosso) dal filo bianco (verde) nei pixel di PixelCopy. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w260dp-h360dp-420dpi", application = CV05Phone::class, shadows = [GlassBenchHeap::class])
class R39CV05BordoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var view: View
  private lateinit var lens: Rect
  private lateinit var copy: Rect

  private fun scene(group: Boolean, check: () -> Unit) {
    val diag = FluidGlassDiagnostics
    val warm = diag.warmUpEnabled
    try {
      diag.resetForTesting()
      diag.forceShaderVerdictsForTesting(true)
      diag.warmUpEnabled = false
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
      compose.mainClock.autoAdvance = false
      compose.setContent {
        FluidTheme(remember { EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false) }) {
          view = LocalView.current
          val page = rememberGlassBackdrop()
          val tint = GlassTint(Color(0xBBDD0000), Color.Red, Color.Transparent)
          val exported = rememberGlassBackdrop()
          val layer = checkNotNull(exported.layerBackdrop)
          SideEffect { layer.onDemand = false }
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.Black))
            Box(Modifier.offset(40.dp, 100.dp).onGloballyPositioned { lens = it.boundsInWindow() }) {
              if (group) FluidGlassButtonGroup(backdrop = page, tint = tint) {
                FluidGlassButtonGroupItem("Filtra", {})
                FluidGlassButtonGroupItem("Ordina", {})
              } else FluidGlassIconButton(onClick = {}, size = 56.dp, backdrop = page, tint = tint) {}
            }
            // Anche l'export deve essere ritagliato. Qui non c'è il secondo ritaglio del layer di posa.
            Box(Modifier.offset(40.dp, 260.dp).size(56.dp)
              .glassSurface(page, tint, shape = FluidCapsuleShape, exports = exported))
            Box(Modifier.offset(160.dp, 260.dp).size(56.dp).onGloballyPositioned { copy = it.boundsInWindow() }
              .drawBehind { drawLayer(layer.graphicsLayer) })
          }
        }
      }
      repeat(30) { frame().recycle() }
      check()
    } finally {
      diag.resetForTesting()
      diag.warmUpEnabled = warm
      FluidGlassProbeDiagnostics.resetForTesting()
    }
  }

  private fun frame(): Bitmap {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    return R39GlassLegibilityBench.capture(compose.activity.window)
  }

  @Test fun ilRitaglioSegueIlCerchioAncheNelMaterialeEsportato() = scene(false) {
    val image = frame()
    val center = copy.center
    val x = center.x.toInt()
    val y = center.y.toInt()
    fun red(x: Int, y: Int) = image.getPixel(x, y) shr 16 and 255
    assertTrue("esportazione vuota", red(x, y) > 90)
    // 54 * sqrt(2) è 3 px fuori dalla sagoma. Senza ritaglio qui arriva il corpo allargato di 8 px.
    for (dx in listOf(-54, 54)) for (dy in listOf(-54, 54)) {
      assertTrue("fuori dalla sagoma ($dx,$dy)", red(x + dx, y + dy) < 10)
    }
    image.recycle()
  }

  @Test fun tondo() = press(false)
  @Test fun gruppo() = press(true)

  private fun press(group: Boolean) = scene(group) {
    assertEquals(2.625f, view.resources.displayMetrics.density, 0f)
    val center = lens.center
    val x = center.x.toInt()
    val top = lens.top.roundToInt()
    val bottom = lens.bottom.roundToInt()
    val topEdges = mutableListOf<Int>()
    val bottomEdges = mutableListOf<Int>()
    val heights = mutableListOf<Int>()
    val wires = mutableListOf<Int>()
    fun sample() {
      val image = frame()
      val pixels = (top - 55 until bottom + 55).map { image.getPixel(x, it) }
      fun red(i: Int) = pixels[i] shr 16 and 255
      fun green(i: Int) = pixels[i] shr 8 and 255
      val first = pixels.indices.first { red(it) >= 80 }
      val last = pixels.indices.last { red(it) >= 80 }
      topEdges += first
      bottomEdges += last
      heights += last - first + 1
      // Sulla soglia esterna il bagliore del dito è ancora spento. Controlliamo entrambe le estremità.
      fun wire(i: Int, step: Int) = maxOf(green(i - step), green(i))
      wires += minOf(wire(first, 1), wire(last, -1))
      image.recycle()
    }
    sample()
    val finger = MaterialFinger(view)
    val at = if (group) Offset(lens.left + 80f, center.y) else center
    finger.down(at)
    repeat(16) { sample() }
    finger.up(at)
    repeat(50) { sample() }
    println("CV05 gruppo=$group lente=$lens altezze=$heights filo=$wires")
    assertTrue("il dito deve deformare il vetro", heights[16] > heights.first())
    assertEquals(heights.first(), heights.last())
    assertTrue("il filo sparisce $wires", wires.all { it >= 20 })
    // La molla può ancora oscillare. Due bordi che arrotondano di un pixel nello stesso istante
    // fanno due pixel di diametro. Il difetto era un salto di due pixel su ciascun bordo.
    for (edge in listOf(topEdges, bottomEdges)) {
      assertTrue("salto a fine rilascio $edge", edge.drop(28).zipWithNext().all { (a, b) -> abs(a - b) <= 1 })
    }
    assertTrue("ultima posa instabile $heights", heights.takeLast(10).all { it == heights.first() })
  }
}
