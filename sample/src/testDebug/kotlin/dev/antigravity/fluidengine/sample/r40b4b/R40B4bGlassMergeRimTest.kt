@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b4b

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.CV05GroupShaders
import dev.antigravity.fluidengine.sample.CV05S25
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R39GlassLegibilityBench
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.glassBodyProbe
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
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
 * R40-B4b · CV-21 · Il filo del bordo mentre due vetri si uniscono o si separano, fotogramma per fotogramma.
 *
 * Il filo cede alla luce del viaggio e torna, ma piano: fino alla R39 perdeva metà della sua forza in due fotogrammi
 * (20,7 livelli su 69 in uno). E la **luce del viaggio resta** (F3.9, F3.10, F3.12c, misurata su Apple): il corpo
 * schiarisce, l'alone si accende. Una cura che spegne la luce fa cadere questa prova.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w180dp-h140dp-xxhdpi", application = CV05S25::class, shadows = [GlassBenchHeap::class])
class R40B4bGlassMergeRimTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  /** Un fotogramma: il contrasto del filo sul fianco, il corpo accanto, e ciò che la ricetta dà allo shader. */
  private class Shot(val rim: Float, val body: Float, val wire: Float, val halo: Float, val stage: Boolean)

  private fun shot(): Bitmap {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    return R39GlassLegibilityBench.capture(compose.activity.window)
  }

  private fun read(b: Bitmap, r: Rect, dark: Boolean): Pair<Float, Float> {
    val y = r.center.y.roundToInt()
    val line = (-32..40).map { dx ->
      (-1..1).map { R39GlassLegibilityBench.luma(b.getPixel((r.left.roundToInt() + dx).coerceIn(0, b.width - 1), y + it)) * 255f }.average().toFloat()
    }
    val page = line.take(6).average().toFloat()
    val edge = (8 until line.size).firstOrNull { if (dark) line[it] - page >= 8f else page - line[it] >= 8f } ?: 32
    val band = line.subList(edge - 2, min(edge + 6, line.size - 8))
    val from = min(edge + 12, line.size - 7)
    val body = line.subList(from, from + 6).average().toFloat()
    return (if (dark) band.max() - max(page, body) else min(page, body) - band.min()) to body
  }

  private fun check(name: String, mode: ThemeMode, interruptAt: Int = -1) {
    val dark = mode == ThemeMode.DARK
    val diag = FluidGlassDiagnostics
    val warm = diag.warmUpEnabled
    val probe = glassBodyProbe
    var shaders: CV05GroupShaders? = null
    var joined by mutableStateOf(false)
    var bounds = Rect.Zero
    var wire = 0f
    var halo = 0f
    try {
      diag.resetForTesting()
      diag.forceShaderVerdictsForTesting(true)
      diag.warmUpEnabled = false
      FluidGlassContainerDiagnostics.resetForTesting()
      FluidGlassContainerDiagnostics.trackForTesting = true
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
      shaders = CV05GroupShaders()
      glassBodyProbe = { _, inputs ->
        wire = inputs.rimDark.alpha
        // L'ombra in viaggio diventa luce: quanta ce n'e' sotto la sagoma, col suo colore.
        halo = inputs.shadowColor.luminance() * max(inputs.shadowContactAlpha, inputs.shadowAmbientAlpha)
      }
      compose.mainClock.autoAdvance = false
      compose.setContent {
        FluidTheme(remember { EngineSettings(themeMode = mode, dynamicColorEnabled = false) }) {
          val page = rememberGlassBackdrop()
          val ns = rememberFluidGlassNamespace()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(MaterialTheme.colorScheme.background))
            Box(Modifier.offset(24.dp, 46.dp)) {
              FluidGlassContainer(spacing = 16.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  val union = if (joined) Modifier.fluidGlassUnion("u", ns) else Modifier
                  Box(Modifier.onGloballyPositioned { bounds = it.boundsInWindow() }.fluidGlassId("a", ns).then(union)
                    .fluidGlass(backdrop = page).size(56.dp, 46.dp))
                  Box(Modifier.fluidGlassId("b", ns).then(union).fluidGlass(backdrop = page).size(56.dp, 46.dp))
                }
              }
            }
          }
        }
      }
      repeat(24) { shot().recycle() }
      val state = FluidGlassContainerDiagnostics.trackedForTesting.last()
      for (join in if (interruptAt >= 0) listOf(true) else listOf(true, false)) {
        val rows = ArrayList<Shot>()
        for (i in 0 until 60) {
          if (i == 1) joined = join
          if (i == interruptAt) joined = !join
          val b = shot()
          val (rim, body) = read(b, bounds, dark)
          b.recycle()
          rows += Shot(rim, body, wire, halo, state.stage != null)
          if (i > 6 && rows.takeLast(4).none { it.stage }) break
        }
        val rest = rows.first()
        val label = "$name ${if (join) "unione" else "separazione"}"
        println("CV21 $label | " + rows.joinToString(" ") { "%s%.0f/%.0f/%.3f/%.2f".format(if (it.stage) "*" else "", it.rim, it.body, it.wire, it.halo) })
        assertTrue("$label: nessun viaggio", rows.any { it.stage })
        val travelling = rows.filter { it.stage }
        // Il filo: niente scatti, ne' in cio' che la ricetta chiede ne' nei pixel.
        // Il valore di mezzo di tre: la sonda sente per un fotogramma anche la superficie di riposo che si prepara.
        val wires = rows.indices.map { i -> rows.subList(max(0, i - 1), min(rows.size, i + 2)).map { it.wire }.sorted().let { it[it.size / 2] } }
        val step = wires.zipWithNext().maxOf { (a, b) -> abs(a - b) } / rest.wire
        assertTrue("$label: il filo cambia di ${step * 100}% in un fotogramma", step <= 0.12f)
        val jump = rows.zipWithNext().maxOf { (a, b) -> a.rim - b.rim }
        assertTrue("$label: il filo perde $jump livelli in un fotogramma", jump <= rest.rim * if (dark) 0.33f else 0.25f)
        assertTrue("$label: il filo sparisce (${rows.minOf { it.rim }})", rows.minOf { it.rim } >= rest.rim * 0.4f)
        assertEquals("$label: il filo torna tutto", rest.wire, rows.last().wire, 0.001f)
        assertEquals("$label: il filo torna tutto", rest.rim, rows.last().rim, 1f)
        // Al colmo cede ancora quanto chiede la luce: la profondita' non cambia, solo il passo.
        if (interruptAt < 0) assertEquals("$label: la profondita'", if (dark) 0.75f else 0.5f, travelling.minOf { it.wire } / rest.wire, 0.06f)
        // La luce del viaggio c'e': il corpo schiarisce e sotto la sagoma si accende l'alone.
        val lift = travelling.maxOf { it.body } - rest.body
        assertTrue("$label: la luce del viaggio e' scomparsa, il corpo schiarisce di $lift", lift >= if (dark) 25f else 6f)
        assertTrue("$label: l'alone del viaggio e' scomparso (${travelling.maxOf { it.halo }})", travelling.maxOf { it.halo } >= 0.05f)
        repeat(12) { shot().recycle() }
      }
    } finally {
      shaders?.close()
      glassBodyProbe = probe
      diag.resetForTesting()
      diag.warmUpEnabled = warm
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassContainerDiagnostics.resetForTesting()
    }
  }

  @Test fun `CV-21 due vetri si uniscono e si separano, in chiaro`() = check("chiaro", ThemeMode.LIGHT)

  @Test fun `CV-21 due vetri si uniscono e si separano, in scuro`() = check("scuro", ThemeMode.DARK)

  @Test fun `CV-21 un'unione ripensata a meta' non fa scattare il filo`() = check("ripensata", ThemeMode.LIGHT, interruptAt = 9)
}
