@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · MG-24 (MyCloud Gallery, nota a MG-10) · **Il ritaglio di 1 dp del menu che si trasforma, visto in Robolectric.**
 *
 * A menu aperto e fermo, le voci devono stare dove sta il vetro: il nodo del pannello delle voci con gli stessi quattro
 * bordi del corpo di vetro (entro mezzo pixel), e nessun ritaglio del viaggio che entri nel pannello. In Robolectric la
 * densità di serie è `mdpi`, dove un pixel è un dp: è lì che MyCloud Gallery ha visto il dp mancante. La prova gira a
 * `mdpi` e a `xhdpi`, e a `mdpi` con l'ancora fra due pixel; scrive le misure in `build/reports/r39-mg24/`.
 *
 * Scrive anche il contrasto delle voci senza velo su foto bianca e nera (il numero «prima» del velo, che è di
 * [R39MG24MorphMenuVeilTest]).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39MG24MorphMenuClipTest {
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

  private val density get() = compose.activity.resources.displayMetrics.density

  private var theme by mutableStateOf(ThemeMode.LIGHT)
  private var photo by mutableStateOf(Color.White)
  private var composed = false

  /** Una composizione sola per prova (la regola di Compose): tema e foto cambiano come stati. */
  private fun openOn(theme: ThemeMode, photo: Color, shiftPx: Float = 0f) {
    if (!composed) {
      this.theme = theme
      this.photo = photo
      compose.setContent {
        R39MG24MorphMenuBench.Scene(this.theme, this.photo) { backdrop -> FluidMorphMenuHost(state, backdrop) }
      }
      composed = true
    } else {
      compose.runOnUiThread {
        this.theme = theme
        this.photo = photo
      }
    }
    R39MG24MorphMenuBench.settle(300, compose, compose.activity.window)
    compose.runOnUiThread { R39MG24MorphMenuBench.open(state, density, shiftPx) }
    R39MG24MorphMenuBench.settle(2_500, compose, compose.activity.window)
  }

  private fun Rect.describe() = "[%.2f, %.2f, %.2f, %.2f]".format(left, top, right, bottom)

  private fun checkClip(tag: String, shiftPx: Float = 0f) {
    openOn(ThemeMode.LIGHT, Color.White, shiftPx)
    val origin = checkNotNull(state.hostOrigin)
    val placed = checkNotNull(state.placement) { "il menu non si è aperto" }
    val panel = placed.current.frame.translate(origin)
    val glass = state.physics.ensurePlan().bounds.translate(origin)
    val node = checkNotNull(R39MG24MorphMenuBench.panelBounds(compose)) { "nessun pannello delle voci" }
    // Il pannello nelle coordinate del nodo delle voci, che dalla R39 sta al pixel più vicino (come `morphMenuPixelFrame`).
    val inLayout = placed.current.frame.let { it.translate(it.left.roundToInt() - it.left, it.top.roundToInt() - it.top) }
    val clip = state.physics.travelClipIn(inLayout, state.journey.clipProgress(state.physics, inLayout))
    val report = buildString {
      append("MG-24 $tag (densità $density, ancora spostata di $shiftPx px)\n")
      append("  pannello (la cornice risolta) ${panel.describe()}\n")
      append("  vetro (il corpo a riposo)     ${glass.describe()}\n")
      append("  nodo delle voci               ${node.describe()}\n")
      append("  ritaglio del viaggio a riposo ${clip ?: "nessuno"}\n")
      append("  voci ${R39MG24MorphMenuBench.labelBounds(compose).entries.joinToString { (k, v) -> "$k ${v.describe()}" }}\n")
    }
    File(out, "ritaglio-$tag.txt").writeText(report)
    println(report)
    val edges = listOf(
      "sinistra" to (node.left - glass.left), "sopra" to (node.top - glass.top),
      "destra" to (node.right - glass.right), "sotto" to (node.bottom - glass.bottom),
    )
    val off = edges.filter { abs(it.second) > 0.5f }
    assertTrue("le voci non stanno dove sta il vetro (${off.joinToString { "${it.first} ${"%.2f".format(it.second)} px" }}):\n$report", off.isEmpty())
    if (clip != null) {
      val inside = clip.left <= 0.5f && clip.top <= 0.5f && clip.right >= node.width - 0.5f && clip.bottom >= node.height - 0.5f
      assertTrue("a menu fermo il ritaglio del viaggio entra nel pannello:\n$report", inside)
    }
  }

  @Test @Config(qualifiers = "it-rIT-w400dp-h720dp-mdpi") fun ritaglioMdpi() = checkClip("mdpi")

  @Test @Config(qualifiers = "it-rIT-w400dp-h720dp-xhdpi") fun ritaglioXhdpi() = checkClip("xhdpi")

  /**
   * Il caso del dp mancante: l'ancora a 0,6 px da un pixel intero (come succede a ogni densità non intera, o con un
   * tasto in una riga che non cade sul pixel). Sulla base il nodo delle voci troncava i bordi in alto e a sinistra
   * (`toInt()`) mentre il vetro li teneva coi decimali: 0,6 px di vetro senza voci, a `mdpi` 0,6 dp.
   */
  @Test @Config(qualifiers = "it-rIT-w400dp-h720dp-mdpi") fun ritaglioFraDuePixel() = checkClip("fra-due-pixel", shiftPx = 0.6f)

  /** Il contrasto delle voci senza velo: il numero «prima» per il velo di MG-24. Solo misura. */
  @Test @Config(qualifiers = "it-rIT-w400dp-h720dp-xhdpi") fun contrastoSenzaVelo() {
    val lines = StringBuilder()
    for ((name, photo) in listOf("bianca" to Color.White, "nera" to Color.Black)) {
      for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
        openOn(theme, photo)
        val image = R39GlassLegibilityBench.capture(compose.activity.window, out, "senza-velo-${theme.name.lowercase()}-$name")
        val contrasts = R39MG24MorphMenuBench.labelBounds(compose).mapValues { (_, b) -> R39GlassLegibilityBench.markContrast(image, b) }
        image.recycle()
        lines.append("${theme.name} foto $name: ")
          .append(contrasts.entries.joinToString { (k, v) -> "$k ${"%.2f".format(v)}:1" }).append('\n')
        compose.runOnUiThread { state.dismiss() }
        R39MG24MorphMenuBench.settle(1_500, compose, compose.activity.window)
      }
    }
    File(out, "contrasto-senza-velo.txt").writeText(lines.toString())
    println(lines)
  }
}
