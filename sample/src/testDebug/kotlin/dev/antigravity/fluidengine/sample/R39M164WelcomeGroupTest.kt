@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomePage
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeSheet
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
 * R39 · M-164 (Pampa Mail, F6.6 Giro 0, critico C1) · **`FluidListGroup(glass = true)` dentro `FluidWelcomeSheet`.** Il
 * foglio del benvenuto è opaco (detent `Large`), ma al suo contenuto arrivava come tela il vetro del foglio, o quella
 * della schermata sotto: il gruppo la campionava e al centro delle schede si vedeva una cucitura di rifrazione. Mail usa
 * `glass = false` nel frattempo.
 *
 * La regola è quella di FY-58 per un contenitore opaco: dentro, nessuna tela da campionare. Qui il contenuto di una pagina
 * del benvenuto legge la tela che trova, con l'host dei modali che ha un fondale (il caso di Mail, `chrome.backdrop`) e
 * una tela della schermata intorno; e il gruppo di vetro, sopra righe colorate, deve essere un fondo pieno (nessuna
 * colonna diversa dalle altre). Catture in `build/reports/r39-m164/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h760dp-xhdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39M164WelcomeGroupTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/r39-m164")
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

  private var seenCanvas: GlassBackdropState? = null
  private var seenCanvasIsGlass = false
  private var contentComposed = false
  private var groupBounds = Rect.Zero

  private fun install(hostBackdrop: Boolean) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val host = rememberFluidGlassModalHostState()
        val page = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalFluidCanvasBackdrop provides page) {
          Box(Modifier.fillMaxSize()) {
            // La pagina sotto: colonne colorate forti, così un campione si vede.
            Canvas(Modifier.fillMaxSize().glassBackdropSource(page)) {
              val colors = listOf(Color.Red, Color.Blue, Color.Yellow, Color.Black, Color.Green)
              val w = size.width / 20f
              for (i in 0 until 20) drawRect(colors[i % colors.size], Offset(i * w, 0f), Size(w, size.height))
            }
            val pages = remember {
              listOf(
                FluidWelcomePage(
                  title = "Benvenuto in Posta",
                  content = {
                    seenCanvas = LocalFluidCanvasBackdrop.current
                    seenCanvasIsGlass = LocalFluidCanvasIsGlass.current
                    contentComposed = true
                    FluidListGroup(glass = true, modifier = Modifier.onGloballyPositioned { groupBounds = it.boundsInWindow() }) {
                      Box(Modifier.fillMaxWidth().height(96.dp))
                    }
                  },
                ),
              )
            }
            FluidWelcomeSheet(visible = true, onFinish = {}, pages = pages)
            FluidGlassModalHost(state = host, backdrop = if (hostBackdrop) page else null)
          }
        }
      }
    }
  }

  private fun settle(ms: Long) {
    var left = ms
    while (left > 0) {
      repeat(4) {
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      }
      R39GlassLegibilityBench.capture(compose.activity.window).recycle()
      left -= 64
    }
  }

  /** La luma di ogni colonna lungo una riga a metà del gruppo, lontano dai bordi: quanto la più diversa si stacca. */
  private fun columnSpread(name: String): Float {
    val image = R39GlassLegibilityBench.capture(compose.activity.window, out, name)
    val d = compose.activity.resources.displayMetrics.density
    val b = groupBounds
    val region = Rect(b.left + 24f * d, b.center.y - 8f * d, b.right - 24f * d, b.center.y + 8f * d)
    val grid = R39GlassLegibilityBench.lumaGrid(image, region)
    image.recycle()
    val columns = FloatArray(grid.first().size) { x -> grid.map { it[x] }.average().toFloat() }
    val mean = columns.average().toFloat()
    return columns.maxOf { abs(it - mean) }
  }

  private fun check(hostBackdrop: Boolean) {
    install(hostBackdrop)
    settle(2_500)
    assertTrue("il contenuto della pagina è composto", contentComposed)
    val spread = columnSpread(if (hostBackdrop) "host-col-fondale" else "host-senza-fondale")
    val line = "M-164 host ${if (hostBackdrop) "con" else "senza"} fondale: tela vista dal contenuto $seenCanvas " +
      "(vetro: $seenCanvasIsGlass); colonna più diversa nel gruppo ${"%.4f".format(spread)} di luma"
    File(out, "${if (hostBackdrop) "con" else "senza"}-fondale.txt").writeText(line + "\n")
    println(line)
    assertNull("$line: dentro il foglio opaco non c'è tela da campionare", seenCanvas)
    assertFalse(line, seenCanvasIsGlass)
    assertTrue("$line: il gruppo è un fondo pieno, senza cuciture", spread <= 0.01f)
  }

  @Test fun conIlFondaleDellHostIlGruppoNonCampiona() = check(hostBackdrop = true)

  @Test fun senzaFondaleIlGruppoNonCampionaLaSchermata() = check(hostBackdrop = false)
}
