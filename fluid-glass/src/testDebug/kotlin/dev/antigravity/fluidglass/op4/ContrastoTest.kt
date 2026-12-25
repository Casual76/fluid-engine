package dev.antigravity.fluidglass.op4

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.LocalFluidReduceTransparency
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.control.LocalHourInk
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.op1.VetroSulPc
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.max
import kotlin.math.pow
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L'ora bianca e la maniglia bianca del comando si leggono in ogni luogo, su ogni Android e in ogni tema, **nel punto peggiore** (design 5.3): si
 * fotografa il comando con l'ora trasparente e si cerca, dove starebbe scritta, il riquadro di 3 x 3 piu' chiaro.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class], qualifiers = "it-w360dp-h780dp-port-mdpi")
class ContrastoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var journey: Journey
  private var glass: VetroSulPc? = null

  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  private fun frames(n: Int) = repeat(n) { Banco.frame(compose.mainClock) }
  private fun settle() {
    val end = System.nanoTime() + 60_000_000_000L
    do { frames(1); Thread.sleep(2); check(System.nanoTime() < end) { "non si ferma" } } while (!::journey.isInitialized || journey.toPrepare != null || journey.passage != null || !journey.guide.isResting)
    frames(40)
  }

  private fun linear(v: Int): Double { val c = v / 255.0; return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4) }
  private fun light(c: Int): Double = 0.2126 * linear(Color.red(c)) + 0.7152 * linear(Color.green(c)) + 0.0722 * linear(Color.blue(c))

  /** Il contrasto col bianco nel riquadro 3 x 3 piu' chiaro di [area]. */
  private fun worst(shot: Bitmap, area: Rect): Double {
    val l = area.left.toInt(); val t = area.top.toInt(); val w = area.width.toInt(); val h = area.height.toInt()
    val seen = Array(h) { y -> DoubleArray(w) { x -> light(shot.getPixel(l + x, t + y)) } }; var top = 0.0
    for (y in 1 until h - 1) for (x in 1 until w - 1) { var s = 0.0; for (j in -1..1) for (i in -1..1) s += seen[y + j][x + i]; top = max(top, s / 9) }
    return 1.05 / (top + .05)
  }

  /** @param solid Riduci trasparenza. @param sharp contrasto alto. */
  private fun measure(theme: ThemeMode = ThemeMode.LIGHT, hours: List<Float> = listOf(12f, 17.4f), solid: Boolean = false, sharp: Boolean = false) {
    if (Build.VERSION.SDK_INT >= 33) glass = VetroSulPc()
    compose.mainClock.autoAdvance = false; val name = "android-${Build.VERSION.RELEASE}-${if (theme == ThemeMode.LIGHT) "chiaro" else "scuro"}${if (compose.activity.resources.configuration.screenWidthDp > 1000) "-tablet" else ""}${if (solid) "-meno-trasparenza" else ""}${if (sharp) "-contrasto-alto" else ""}"
    var ink by mutableStateOf(androidx.compose.ui.graphics.Color.White)
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = theme, highContrast = sharp), systemBars = false) {
        val context = LocalContext.current; val density = LocalDensity.current; val world = remember { SandWorld(density.density, Stage.largeText(density.fontScale), context.assets) { null } }
        CompositionLocalProvider(LocalHourInk provides ink, LocalFluidReduceTransparency provides solid) { JourneyApp(remember { JourneyPrefs(context) }, world, RegiaStart(Step.Collect, 12f, "costa"), watch = { journey = it }) }
      }
    }
    settle(); compose.runOnUiThread { journey.next() }; settle()
    val slider = compose.onAllNodes(hasContentDescription("Ora del luogo")).fetchSemanticsNodes().single(); val b = slider.boundsInRoot; val d = journey.stage.density.density
    // L'ora sta a destra del cursore: 6 dp piu' in la', larga una cinquantina, alta 14. La maniglia corre fra i due capi della pista, alta 24.
    val written = Rect(b.right + 6 * d, b.center.y - 8 * d, b.right + 52 * d, b.center.y + 8 * d)
    val found = ArrayList<Pair<Double, String>>(); val around = ArrayList<Pair<Double, String>>()
    for (place in PlaceKeys) for (hour in hours) {
      compose.runOnUiThread { journey.story.place = place; slider.config[SemanticsActions.SetProgress].action!!(hour) }; frames(60)
      if (place == "costa" && hour == 12f) { compose.runOnUiThread { ink = androidx.compose.ui.graphics.Color.White }; frames(2); Banco.shot(compose.activity.window).let { Banco.save(it, "contrasto/$name.png"); it.recycle() } }
      compose.runOnUiThread { ink = androidx.compose.ui.graphics.Color.Transparent }; frames(2); val shot = Banco.shot(compose.activity.window)
      val thumb = b.left + 10 * d + (b.width - 20 * d) * hour / 24f; val above = Rect(b.left + 10 * d, b.center.y - 12 * d, thumb - 26 * d, b.center.y - 5 * d)
      found += worst(shot, written) to "$place alle $hour"; if (above.width > 8 * d) around += worst(shot, above) to "$place alle $hour"; shot.recycle()
    }
    found.sortBy { it.first }; around.sortBy { it.first }
    println("CONTRASTO $name: ora " + found.joinToString("; ") { (c, w) -> "%.1f %s".format(c, w) } + " | maniglia " + around.joinToString("; ") { (c, w) -> "%.1f %s".format(c, w) })
    assertTrue("$name, l'ora sotto 4,5: ${found.takeWhile { it.first < 4.5 }}", found.first().first >= 4.5)
    assertTrue("$name, la maniglia sotto 3: ${around.takeWhile { it.first < 3.0 }}", around.first().first >= 3.0)
  }

  @Test fun telefono() = measure(hours = listOf(9f, 12f, 14.6f, 17.4f))
  @Test fun telefonoScuro() = measure(ThemeMode.DARK, listOf(12f))
  @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") @Test fun tabletSdraiato() = measure(hours = listOf(12f))
  // Android 13 e 14 sul PC non si fotografano: la loro Skia non compila gli shader dell'engine. Il vetro e' lo stesso di Android 15.
  @Test fun menoTrasparenza() = measure(hours = listOf(12f), solid = true)
  @Test fun menoTrasparenzaScuro() = measure(ThemeMode.DARK, listOf(12f), solid = true)
  @Test fun contrastoAlto() = measure(hours = listOf(12f), sharp = true)
  @Test fun contrastoAltoScuro() = measure(ThemeMode.DARK, listOf(12f), sharp = true)
  @Config(sdk = [32]) @Test fun android12MenoTrasparenza() = measure(hours = listOf(12f), solid = true)
  @Config(sdk = [32]) @Test fun android12ContrastoAlto() = measure(hours = listOf(12f), sharp = true)
  @Config(sdk = [28]) @Test fun android9MenoTrasparenza() = measure(hours = listOf(12f), solid = true)
  @Config(sdk = [28]) @Test fun android9ContrastoAlto() = measure(hours = listOf(12f), sharp = true)
  @Config(sdk = [32]) @Test fun android12() = measure()
  @Config(sdk = [32]) @Test fun android12Scuro() = measure(ThemeMode.DARK, listOf(12f))
  @Config(sdk = [28]) @Test fun android9() = measure()
  @Config(sdk = [28]) @Test fun android9Scuro() = measure(ThemeMode.DARK, listOf(12f))
}
