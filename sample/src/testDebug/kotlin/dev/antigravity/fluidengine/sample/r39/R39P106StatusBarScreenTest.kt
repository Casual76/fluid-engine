package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdge
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeSide
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tab S9. A sinistra FluidScreen, a destra il solo bordo con lo stesso fondo e lo stesso disegno.
 * Le righe fitte rappresentano l'inchiostro dei messaggi. La loro media mostra la macchia grigia
 * anche dove la sfocatura le ha rese illeggibili. Confrontiamo anche righe adiacenti per trovare stacchi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-340dpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39P106StatusBarScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @After fun reset() = FluidGlassDiagnostics.resetForTesting()
  @Test fun chiaro() = measure(ThemeMode.LIGHT)
  @Test fun scuro() = measure(ThemeMode.DARK)

  private fun measure(theme: ThemeMode) {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    val d = compose.activity.resources.displayMetrics.density
    fun px(dp: Int) = (dp * d).roundToInt()
    val status = px(24)
    lateinit var root: View
    lateinit var list: LazyListState
    var ground = 0
    var bar = 0.dp
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = theme, dynamicColorEnabled = false) }) {
        list = rememberLazyListState()
        root = LocalView.current
        bar = FluidScreenDefaults.topBarHeight()
        val background = MaterialTheme.colorScheme.background
        ground = R39Pixels.luminance(background.toArgb())
        val ink = if (theme == ThemeMode.DARK) Color.White else Color.Black
        val marks = Modifier.background(background).drawBehind {
          for (x in 0 until size.width.toInt() step 16) {
            drawRect(ink, Offset(x.toFloat(), 0f), Size(4f, size.height))
          }
        }
        Row(Modifier.fillMaxSize()) {
          FluidScreen("Chat", modifier = Modifier.weight(1f), onBack = {}, listState = list,
            horizontalPadding = 0.dp, itemSpacing = 0.dp,
            actions = { FluidBarAction(FluidIcons.Add, "Aggiungi", {}) }) {
            items(36) { Box(Modifier.fillMaxWidth().height(80.dp).then(marks)) }
          }
          Box(Modifier.weight(1f)) {
            val backdrop = rememberGlassBackdrop()
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).then(marks))
            FluidScrollEdge(backdrop, FluidScrollEdgeSide.Top, height = bar)
          }
        }
      }
    }
    R39Pixels.settle(compose, 300)
    compose.runOnIdle {
      ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, status, 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true).build())
    }
    R39Pixels.settle(compose, 500)
    assertEquals(70f, bar.value, 0.6f)
    fun capture(): Bitmap {
      R39Pixels.copyWindow(compose.activity)?.recycle()
      return checkNotNull(R39Pixels.copyWindow(compose.activity))
    }
    val start = capture()
    compose.runOnIdle { runBlocking { list.scrollToItem(6) } }
    R39Pixels.settle(compose, 1200)
    val image = capture()
    val out = File("build/r39-p106").apply { mkdirs() }
    File(out, "$theme.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }

    // 16 periodi interi, fuori dall'inchiostro del titolo e lontano dai comandi.
    fun row(source: Bitmap, y: Int, x: Int = 0) = IntArray(256) {
      R39Pixels.luminance(source.getPixel(x + px(90) + it, y))
    }
    fun delta(source: Bitmap, y: Int, x: Int = 0) = abs(row(source, y, x).average() - ground)
    fun contrast(y: Int) = row(image, y).let { it.max() - it.min() }
    val top = (1 until status).maxOf { delta(image, it) }
    val reference = (1 until status).maxOf { delta(image, it, image.width / 2) }
    val step = (1..px(70)).maxOf { abs(delta(image, it) - delta(image, it - 1)) }
    val profile = listOf(2, 12, 23, 24, 28, 36, 47, 60, 70, 90, 144).map {
      "$it dp=" + delta(image, px(it)).roundToInt() + "/" + delta(image, px(it), image.width / 2).roundToInt()
    }
    println("P-106 $theme fondo=$ground, stato=$top, striscia=$reference, salto=$step, " +
      "contrasto ai tasti=${contrast(px(47))}, in pagina=${contrast(px(144))}, schermata/striscia=$profile")
    assertTrue("In cima alla lista la barra è pulita", delta(start, status / 2) <= 3)
    assertTrue("In pagina si distinguono le righe", contrast(px(144)) > 180)
    assertTrue("Sotto i comandi le righe sono sfocate", contrast(px(47)) < 45)
    assertTrue("La coda conserva il velo progressivo", delta(image, px(90)) in 12.0..70.0)
    assertTrue("Nessuna banda netta nella fascia alta, salto $step", step <= 5)
    assertTrue("Dietro la barra di stato deve restare il fondo, scarto $top", top <= 3)
    start.recycle()
    image.recycle()
  }
}
