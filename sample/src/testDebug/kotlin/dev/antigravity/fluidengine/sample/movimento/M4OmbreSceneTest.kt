@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.movimento

import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassDrawInputs
import dev.antigravity.fluidengine.ui.glass.field.GlassShadowSpec
import dev.antigravity.fluidengine.ui.glass.field.glassBodyProbe
import dev.antigravity.fluidengine.ui.glass.field.glassShadowDrawProbe
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import dev.antigravity.fluidengine.ui.theme.rememberRouteMotionSignals
import java.io.File
import java.time.Duration
import kotlin.math.abs
import org.junit.After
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
 * M4 · Le ombre che saltano (diagnosi `sessioni/movimento/ombre-pop`, parti B), guardate fotogramma per fotogramma in una
 * scena vera: il nodo dell'ombra a riposo ([glassShadowDrawProbe]) dice quale ombra disegna **quando si ridisegna**; un
 * fotogramma in cui non si ridisegna tiene sullo schermo l'ultima. Formato telefono (411 × 891 dp).
 *
 *  - **B1, il cambio di pagina.** Due pagine in un [FluidPageHost], ognuna con la qualità del vetro come la dà
 *    `FluidScreen` (il tetto delle transizioni di `RouteMotionSignals`) e una capsula `fluidGlass()` sopra il suo fondo.
 *    In R8 l'ombra scende al 25 % in un fotogramma quando la pagina parte, e all'arrivo il tetto torna a 1 senza che
 *    niente ridisegni l'ombra: resta al 25 % finché qualcos'altro non la ridisegna.
 *  - **B2, la prima lettura.** Una capsula compare sopra uno sfondo a righe di testo (il lettore finto della sonda per
 *    celle, [FluidGlassProbeDiagnostics.readerInWindowForTesting]): in R8 l'ombra passa da quella di serie a quella sul
 *    testo (×4,9) in un fotogramma, alla prima lettura.
 *
 * Con `M4_OMBRE_CSV=<cartella>` scrive i numeri di ogni fotogramma per le tavole del rapporto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class M4OmbreSceneTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val display = RenderNode("M4 ombre")
  private val previousBody = glassBodyProbe
  private val previousReader = FluidGlassProbeDiagnostics.readerInWindowForTesting

  /** L'ultima ombra che ogni nodo ha disegnato: quella che il fotogramma mostra. */
  private val onScreen = LinkedHashMap<Any, GlassShadowSpec?>()
  private var redraws = 0

  @Before fun hooks() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(true)
    glassShadowDrawProbe = { node, spec: GlassShadowSpec? ->
      onScreen[node] = spec
      redraws++
    }
  }

  @After fun release() {
    glassShadowDrawProbe = null
    glassBodyProbe = previousBody
    FluidGlassProbeDiagnostics.readerInWindowForTesting = previousReader
    FluidGlassDiagnostics.resetForTesting()
    display.discardDisplayList()
  }

  private fun GlassShadowSpec?.total(): Float = if (this == null) 0f else (contactAlpha + ambientAlpha) * color.alpha

  private fun frame() {
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
    compose.runOnUiThread {
      val view = compose.activity.window.decorView
      display.setPosition(0, 0, view.width, view.height)
      val canvas = display.beginRecording()
      try { view.draw(canvas) } finally { display.endRecording() }
    }
  }

  private fun csv(name: String, header: String, rows: List<String>) {
    val dir = System.getenv("M4_OMBRE_CSV") ?: return
    File(dir).mkdirs()
    File(dir, name).writeText((listOf(header) + rows).joinToString("\n"))
  }

  // ---- B1 · il cambio di pagina ---------------------------------------------------------------------------------

  @Composable
  private fun Page(key: Int) {
    // Come `FluidScreen`: la qualità del vetro della pagina, col tetto del movimento fra pagine.
    val signals = LocalRouteMotionSignals.current
    val quality = rememberFluidGlassQuality { signals.glassQuality }
    val backdrop = rememberGlassBackdrop()
    CompositionLocalProvider(LocalFluidGlassQuality provides quality) {
      Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.background)) {
          repeat(30) { row ->
            Box(Modifier.padding(horizontal = 24.dp, vertical = 9.dp).fillMaxWidth(if (row % 3 == 2) 0.6f else 0.9f)
              .height(10.dp).background(if (key == 0) Color(0xFF8E8E93) else Color(0xFF3A3A3C)))
          }
        }
        Box(Modifier.offset(40.dp, 220.dp).size(156.dp, 56.dp).fluidGlass(backdrop = backdrop))
      }
    }
  }

  @Test fun b1CambioDiPaginaChiaro() = route(dark = false)

  @Test fun b1CambioDiPaginaScuro() = route(dark = true)

  private fun route(dark: Boolean) {
    var stack by mutableStateOf(listOf(0))
    lateinit var pages: FluidPageHostState
    val lens = mutableListOf<Float>()
    glassBodyProbe = { _, inputs: GlassDrawInputs -> lens += inputs.refraction }
    compose.mainClock.autoAdvance = false
    compose.setContent {
      CompositionLocalProvider(LocalRouteMotionSignals provides rememberRouteMotionSignals()) {
        FluidTheme(settings = remember {
          EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)
        }) {
          pages = rememberFluidPageHostState()
          FluidPageHost(stack, onBack = { stack = stack.dropLast(1) }, state = pages) { key -> Page(key) }
        }
      }
    }
    repeat(30) { frame() }
    check(onScreen.isNotEmpty()) { "l'ombra della capsula si è disegnata" }
    val rest = onScreen.values.maxOf { it.total() }
    assertTrue("l'ombra della capsula c'è: $rest", rest > 0.05f)
    val lensAtRest = lens.lastOrNull() ?: Float.NaN

    // Il push. Il nodo dell'ombra può essere lo stesso oggetto per le due pagine (l'host riusa i nodi di una pagina
    // uguale): si guarda ogni nodo sullo schermo, a ogni fotogramma, e il suo passo da quello di prima.
    compose.runOnUiThread { stack = listOf(0, 1) }
    val rows = mutableListOf<String>()
    var arrived = -1
    var worst = 0f
    val previous = HashMap<Any, Float>()
    onScreen.forEach { (node, spec) -> previous[node] = spec.total() }
    for (i in 0 until 60) {
      val before = redraws
      frame()
      for ((node, spec) in onScreen) {
        val now = spec.total()
        val was = previous[node]
        if (was != null) worst = maxOf(worst, abs(now - was))
        previous[node] = now
      }
      if (arrived < 0 && i > 2 && !pages.isMoving) arrived = i
      val shown = onScreen.values.map { it.total() }
      rows += "${(i + 1) * 16},${if (pages.isMoving) 1 else 0},${redraws - before},${onScreen.size}," +
        "${"%.5f".format(shown.minOrNull() ?: 0f)},${"%.5f".format(shown.maxOrNull() ?: 0f)},${"%.4f".format(lens.lastOrNull() ?: Float.NaN)}"
    }
    csv("b1-cambio-di-pagina-${if (dark) "scuro" else "chiaro"}.csv", "ms,in_movimento,ridisegni,nodi,ombra_min,ombra_max,lente", rows)
    rows.forEach { println("M4B1SCENA | $it") }
    check(arrived > 0) { "la pagina è arrivata" }
    val after = onScreen.values.map { it.total() }
    println("M4B1SCENA | riposo $rest, arrivo dopo ${(arrived + 1) * 16} ms, ombre dopo l'arrivo $after, salto peggiore $worst, " +
      "lente a riposo $lensAtRest, l'ultima disegnata ${lens.lastOrNull()}")
    assertTrue("dopo l'arrivo l'ombra è piena: $after contro $rest", after.all { abs(it - rest) <= rest * 0.02f })
    assertTrue("l'ombra non cambia in un fotogramma durante il cambio di pagina: $worst", worst <= rest * 0.05f)
  }

  // ---- B2 · la prima lettura sopra il testo ------------------------------------------------------------------------

  /** Righe di testo: una riga di celle su quattro ha due celle scure su tre (luminanza ≈0,8, trama piena). */
  private fun textLike(dark: Boolean): (Rect) -> Color = { cell ->
    val col = (cell.left / cell.width.coerceAtLeast(1f)).toInt()
    val row = (cell.top / cell.height.coerceAtLeast(1f)).toInt()
    val ink = row % 4 == 0 && col % 3 != 0
    if (dark) (if (ink) Color(0xFFE5E5EA) else Color(0xFF1C1C1E)) else (if (ink) Color(0xFF1C1C1E) else Color.White)
  }

  @Test fun b2PrimaLetturaChiaro() = firstReading(dark = false)

  @Test fun b2PrimaLetturaScuro() = firstReading(dark = true)

  private fun firstReading(dark: Boolean) {
    FluidGlassProbeDiagnostics.readerInWindowForTesting = textLike(dark)
    var shown by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember {
        EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)
      }) {
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.background))
          if (shown) Box(Modifier.offset(40.dp, 220.dp).size(156.dp, 56.dp).fluidGlass(backdrop = backdrop))
        }
      }
    }
    repeat(10) { frame() }
    compose.runOnUiThread { shown = true }
    val rows = mutableListOf<String>()
    val totals = mutableListOf<Float>()
    for (i in 0 until 60) {
      val before = redraws
      frame()
      val now = onScreen.values.firstOrNull().total()
      totals += now
      rows += "${i * 16},${redraws - before},${"%.5f".format(now)}"
    }
    csv("b2-prima-lettura-${if (dark) "scuro" else "chiaro"}.csv", "ms,ridisegni,ombra", rows)
    rows.forEach { println("M4B2SCENA | $it") }
    val drawn = totals.filter { it > 0f }
    check(drawn.isNotEmpty()) { "la capsula ha disegnato la sua ombra" }
    val rest = drawn.first()
    val final = drawn.last()
    val worst = drawn.zipWithNext { a, b -> abs(b - a) }.maxOrNull() ?: 0f
    println("M4B2SCENA | prima ombra $rest, ultima $final, salto peggiore $worst, letture ${FluidGlassProbeDiagnostics.totalReadings}")
    val change = final - rest
    assertTrue("la sonda ha letto il testo e l'ombra sul testo è arrivata: $rest → $final", change > rest * 0.4f)
    // A 60 fotogrammi al secondo (il passo di questa prova) la dissolvenza di 300 ms non porta più di un quarto del cambio
    // in un fotogramma, e dal 10 al 90 % passano almeno 100 ms; in R8 tutta l'ombra sul testo arriva in un fotogramma.
    val from = totals.indexOfFirst { it > 0f && it >= rest + change * 0.1f }
    val to = totals.indexOfFirst { it > 0f && it >= rest + change * 0.9f }
    println("M4B2SCENA | dal 10 al 90 %: ${(to - from) * 16} ms")
    assertTrue("nessun salto d'ombra fra due fotogrammi: $worst su $change", worst <= change * 0.25f)
    assertTrue("dal 10 al 90 % in ${(to - from) * 16} ms", (to - from) * 16 >= 100)
  }
}
