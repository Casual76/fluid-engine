@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import java.io.File
import java.lang.reflect.Modifier as JavaModifier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · MG-24 (MyCloud Gallery) · **Il velo di leggibilità di `FluidMorphMenuHost`.** Nel visore di foto il menu sta sopra
 * immagini molto chiare o molto scure, e senza un velo non si garantiva il contrasto del testo delle voci. Con
 * `legibilityVeil = true` il pannello prende la pellicola fitta per le foto (`GlassDefaults.paneTintOnPhoto()`, FY-67):
 * ogni voce sta ad almeno **4,5:1** dal vetro su foto bianca e nera, nel tema chiaro e nello scuro. Di serie il velo è
 * spento e il menu è quello di prima.
 *
 * Più la firma: quella di prima (`state`, `backdrop`, `modifier`) resta nel bytecode, nascosta.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h720dp-xhdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39MG24MorphMenuVeilTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/r39-mg24")
  private var warmUpWas = true
  private val state = FluidMorphMenuState()

  private var smallBodies: List<String> = emptyList()

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    smallBodies = R39MG24MorphMenuBench.installSmallBodies()
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
    compose.mainClock.autoAdvance = false
    out.mkdirs()
  }

  @After fun stop() {
    R39MG24MorphMenuBench.removeSmallBodies(smallBodies)
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

  private var theme by mutableStateOf(ThemeMode.LIGHT)
  private var photo by mutableStateOf(Color.White)

  @Test fun conIlVeloLeVociSiLeggonoSuFotoBiancheENere() {
    compose.setContent {
      R39MG24MorphMenuBench.Scene(theme, photo) { backdrop: GlassBackdropState ->
        FluidMorphMenuHost(state, backdrop, legibilityVeil = true)
      }
    }
    val density = compose.activity.resources.displayMetrics.density
    val lines = StringBuilder()
    val failures = mutableListOf<String>()
    for ((name, color) in listOf("bianca" to Color.White, "nera" to Color.Black)) {
      for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
        compose.runOnUiThread {
          theme = mode
          photo = color
        }
        R39MG24MorphMenuBench.settle(300, compose, compose.activity.window)
        compose.runOnUiThread { R39MG24MorphMenuBench.open(state, density) }
        R39MG24MorphMenuBench.settle(2_500, compose, compose.activity.window)
        val image = R39GlassLegibilityBench.capture(compose.activity.window, out, "velo-${mode.name.lowercase()}-$name")
        val bounds = R39MG24MorphMenuBench.labelBounds(compose)
        assertEquals("tutte le voci sono a schermo: $bounds", R39MG24MorphMenuBench.labels.size, bounds.size)
        val contrasts = bounds.mapValues { (_, b) -> R39GlassLegibilityBench.markContrast(image, b) }
        image.recycle()
        val line = "${mode.name} foto $name: " + contrasts.entries.joinToString { (k, v) -> "$k ${"%.2f".format(v)}:1" }
        lines.append(line).append('\n')
        contrasts.filterValues { it < 4.5f }.forEach { (k, v) -> failures += "$line → «$k» a ${"%.2f".format(v)}:1" }
        compose.runOnUiThread { state.dismiss() }
        R39MG24MorphMenuBench.settle(1_500, compose, compose.activity.window)
      }
    }
    File(out, "contrasto-con-velo.txt").writeText(lines.toString())
    println(lines)
    assertTrue("voci sotto 4,5:1 col velo:\n${failures.joinToString("\n")}", failures.isEmpty())
  }

  @Test fun laFirmaDiPrimaRestaNascosta() {
    val all = Class.forName("dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuKt").declaredMethods
      .filter { it.name == "FluidMorphMenuHost" && JavaModifier.isPublic(it.modifiers) }
      .map { m -> m.parameterTypes.toList().let { p -> p.subList(0, p.indexOf(Composer::class.java)) } }
    val old = listOf(FluidMorphMenuState::class.java, GlassBackdropState::class.java, Modifier::class.java)
    assertTrue("la firma della R38 resta: $all", old in all)
    assertTrue("e quella nuova ha il velo in coda: $all", (old + java.lang.Boolean.TYPE) in all)
    assertEquals(2, all.size)
  }
}
