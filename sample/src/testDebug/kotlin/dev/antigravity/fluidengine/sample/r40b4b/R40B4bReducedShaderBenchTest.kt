@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b4b

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.CV05GroupShaders
import dev.antigravity.fluidengine.sample.CV05S25
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R39GlassLegibilityBench
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.SharedRuntimeShaders
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.hypot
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
import org.robolectric.util.ReflectionHelpers

/**
 * R40-B4b · Il terzo vetro di una riga, sul banco, resta senza corpo quando i tre stanno nello stesso campo. **Non e' un
 * difetto dell'engine**: Skia sul PC non accetta il programma dei gruppi con otto lastre, e [CV05GroupShaders] ne mette in
 * cache uno con due soli giri, che legge le lastre 0 e 1. Qui lo stesso programma legge la 1 e la 2: il vetro che manca
 * cambia posto (il primo invece del terzo) senza toccare altro, e il campo che l'engine gli passa ha sempre tre lastre.
 *
 * Chi misura un vetro in un campo di tre o piu' sul PC guardi i primi due, o sposti gli indici come qui.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w340dp-h420dp-xhdpi", application = CV05S25::class, shadows = [GlassBenchHeap::class])
class R40B4bReducedShaderBenchTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  /** I due programmi dei gruppi con due giri, spostati di una lastra: leggono la 1 e la 2 invece della 0 e della 1. */
  private class ShiftedBody : AutoCloseable {
    private val cache =
      ReflectionHelpers.getStaticField<MutableMap<String, RuntimeShader>>(SharedRuntimeShaders::class.java, "shaders")
    private val before = HashMap<String, RuntimeShader?>()

    init {
      for (source in listOf(GlassShaderSources.Body8.text, GlassShaderSources.BodyFilms8.text)) {
        val shifted = Loop.replace(source) { loop ->
          loop.value.replace("i < 8; ++i", "i < 2; ++i").replace("[i]", "[i + 1]")
            .replace("float(i) >=", "float(i + 1) >=").replace("glassFilmAt(i)", "glassFilmAt(i + 1)")
        }
        check(shifted != source) { "il ciclo delle lastre non c'e' piu'" }
        before[source] = cache.put(source, RuntimeShader(shifted))
      }
    }

    override fun close() = before.forEach { (source, shader) -> if (shader == null) cache.remove(source) else cache[source] = shader }

    private companion object {
      /** Un ciclo sulle otto lastre, dal `for` alla graffa che lo chiude (quattro spazi, come nel nucleo). */
      val Loop = Regex("(?s)    for \\(int i = 0; i < 8; \\+\\+i\\) \\{.*?\\n    \\}")
    }
  }

  private val bounds = HashMap<String, Rect>()
  private var on by mutableStateOf(false)
  private var born by mutableStateOf(false)

  private fun step() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun shot(): Bitmap {
    step()
    return R39GlassLegibilityBench.capture(compose.activity.window)
  }

  private fun settle() {
    repeat(4) { step() }
    shot().recycle()
    repeat(12) { step() }
    shot().recycle()
    repeat(6) { step() }
  }

  private fun bench(
    mode: ThemeMode, bg: Color, shift: Boolean, reduced: Boolean = false, body: @Composable (FluidGlassNamespace) -> Unit, run: () -> Unit,
  ) {
    val diag = FluidGlassDiagnostics
    val warm = diag.warmUpEnabled
    var shaders: CV05GroupShaders? = null
    var shifted: ShiftedBody? = null
    try {
      diag.resetForTesting()
      diag.forceShaderVerdictsForTesting(true)
      diag.warmUpEnabled = false
      diag.enabled = true
      FluidGlassContainerDiagnostics.resetForTesting()
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
      shifted = if (shift) ShiftedBody() else null
      shaders = CV05GroupShaders()
      compose.mainClock.autoAdvance = false
      compose.setContent {
        FluidTheme(remember { EngineSettings(themeMode = mode, dynamicColorEnabled = false) }) {
          val page = rememberGlassBackdrop()
          val ns = rememberFluidGlassNamespace()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(bg))
            CompositionLocalProvider(
              LocalGlassBackdrop provides page,
              LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
            ) { Box(Modifier.offset(24.dp, 24.dp)) { body(ns) } }
          }
        }
      }
      settle()
      run()
    } finally {
      shaders?.close()
      shifted?.close()
      diag.resetForTesting()
      diag.warmUpEnabled = warm
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassContainerDiagnostics.resetForTesting()
    }
  }

  private fun Modifier.at(key: String) = onGloballyPositioned { bounds[key] = it.boundsInWindow() }

  /** Il colore medio del corpo del vetro di [key], sopra il glifo. */
  private fun body(b: Bitmap, key: String): FloatArray {
    val r = bounds.getValue(key)
    val out = FloatArray(3)
    var n = 0
    for (y in (r.center.y - r.height * 0.36f).roundToInt()..(r.center.y - r.height * 0.26f).roundToInt()) {
      for (x in (r.center.x - 8).roundToInt()..(r.center.x + 8).roundToInt()) {
        val p = b.getPixel(x, y)
        out[0] += (p shr 16 and 255).toFloat()
        out[1] += (p shr 8 and 255).toFloat()
        out[2] += (p and 255).toFloat()
        n++
      }
    }
    return FloatArray(3) { out[it] / n }
  }

  private fun FloatArray.from(bg: Color): Float =
    hypot(hypot(this[0] - bg.red * 255f, this[1] - bg.green * 255f), this[2] - bg.blue * 255f)

  /** Quanto si vede il vetro di [key] rispetto a quello, acceso, di [reference]: 1 acceso, 0,38 spento. */
  private fun share(b: Bitmap, key: String, reference: Float, bg: Color) = body(b, key).from(bg) / reference

  private val paper = Color(0xFFF2F2F7)
  private var plane: FluidGlassContainerState? = null

  /** La riga del rapporto: due tasti accesi, poi una spunta. Il corpo di ognuno rispetto a un tasto da solo. */
  private fun row(name: String, shift: Boolean): List<Float> {
    var out = emptyList<Float>()
    bench(ThemeMode.LIGHT, paper, shift, body = { ns ->
      Column(verticalArrangement = Arrangement.spacedBy(70.dp)) {
        FluidGlassContainer(spacing = 16.dp) {
          plane = currentFluidGlassContainer(FluidCapsuleShape)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.at("uno")) { FluidGlassButton("Salva", {}, Modifier.fluidGlassId("uno", ns), style = FluidGlassButtonStyle.Prominent) }
            Box(Modifier.at("due")) { FluidGlassButton("Copia", {}, Modifier.fluidGlassId("due", ns), style = FluidGlassButtonStyle.Prominent) }
            if (born) FluidGlassIconButton({}, Modifier.fluidGlassId("tre", ns).at("tre"), style = FluidGlassButtonStyle.Prominent) {
              FluidIcon(FluidIcons.Check, "tre")
            }
          }
        }
        FluidGlassContainer { Box(Modifier.at("solo")) { FluidGlassButton("Solo", {}, style = FluidGlassButtonStyle.Prominent) } }
      }
    }) {
      born = true
      for (i in 0..60) {
        val b = shot()
        if (i == 40 || i == 60) {
          val reference = body(b, "solo").from(paper)
          out = listOf("uno", "due", "tre").map { share(b, it, reference, paper) }
          println("B4B indici $name f=$i lastre=${plane!!.restFields.map { it.slabs.size }} corpi=" + out.joinToString(" ") { "%.2f".format(it) })
        }
        b.recycle()
      }
      assertEquals("$name: le lastre che l'engine passa al campo", listOf(3), plane!!.restFields.map { it.slabs.size })
    }
    return out
  }

  private fun assertMissing(name: String, seen: List<Float>, missing: Int) = seen.forEachIndexed { i, share ->
    if (i == missing) assertTrue("$name: il vetro $i c'e' ($share)", share < 0.1f)
    else assertEquals("$name: il vetro $i", 1f, share, 0.1f)
  }

  @Test fun `con le lastre 0 e 1 manca il terzo vetro`() = assertMissing("0 e 1", row("0 e 1", shift = false), missing = 2)

  @Test fun `con le lastre 1 e 2 manca il primo e il terzo c'e'`() = assertMissing("1 e 2", row("1 e 2", shift = true), missing = 0)
}
