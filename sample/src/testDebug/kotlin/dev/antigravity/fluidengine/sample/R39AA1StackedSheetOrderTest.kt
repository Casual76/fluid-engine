@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OrderTablet = "it-rIT-w753dp-h1205dp-port-mdpi"
private const val OrderPhone = "it-rIT-w411dp-h891dp-port-mdpi"

/**
 * AA-1 · Il foglio che resta in scena non cambia materiale quando quello sotto se ne va, in qualunque ordine si chiudano.
 *
 * Il foglio sotto ha il colore della pagina: quello che passa dietro il vetro non cambia, e ogni gradino fra due fotogrammi
 * vicini è il materiale che scatta. Con un colore diverso si misura anche il passaggio vero del foglio che scende.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AA1StackedSheetOrderTest : R39TabletGlass() {
  override val width get() = compose.activity.resources.configuration.screenWidthDp
  override val height get() = compose.activity.resources.configuration.screenHeightDp

  private enum class Kind { Portal, Sheet }

  private var theme by mutableStateOf(ThemeMode.LIGHT)
  private var kind by mutableStateOf(Kind.Portal)
  private var still by mutableStateOf(false)
  private var full by mutableStateOf(false)
  private var one by mutableStateOf(false)
  private var two by mutableStateOf(false)
  private var three by mutableStateOf(false)
  private var below by mutableStateOf(Page)
  private val failures = mutableListOf<String>()

  @Composable private fun Second(visible: Boolean, close: () -> Unit, size: Int) {
    val body: @Composable () -> Unit = { Box(Modifier.fillMaxWidth().height(size.dp)) }
    FluidGlassModalPortal(visible = visible && kind == Kind.Portal, onDismissRequest = close,
      presentation = FluidGlassModalPresentation.Sheet, paneTitle = "Sopra $size") { body() }
    FluidGlassSheet(visible && kind == Kind.Sheet, close, detents = setOf(FluidSheetDetent.Height(size.dp)),
      paneTitle = "Sopra $size") { body() }
  }

  private fun scene() {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = theme, dynamicColorEnabled = false, reducedMotion = still)) {
        val host = rememberFluidGlassModalHostState()
        val photo = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(photo).background(Page))
            FluidGlassSheet(one && !full, { one = false }, detents = setOf(FluidSheetDetent.Height(480.dp)), paneTitle = "Sotto") {
              Box(Modifier.fillMaxSize().background(below))
            }
            FluidGlassModalPortal(visible = one && full, onDismissRequest = { one = false },
              presentation = FluidGlassModalPresentation.FullScreen, paneTitle = "Pagina sotto") {
              Box(Modifier.fillMaxWidth().height(1300.dp).background(below))
            }
            Second(two, { two = false }, 260)
            Second(three, { three = false }, 180)
            FluidGlassModalHost(host, photo)
          }
        }
      }
    }
    frames(8)
  }

  private fun ui(block: () -> Unit) = compose.runOnUiThread(block)

  /** Il vetro del foglio che resta: una griglia lontana dai bordi curvi e dal filo di luce. */
  private fun glass(): IntArray {
    val image = R39GlassLegibilityBench.capture(window)
    val xs = (1..7).map { width * it / 8 }
    val ys = listOf(130, 100, 70, 40).map { height - it }
    return IntArray(xs.size * ys.size) { image.getPixel(xs[it % xs.size], ys[it / xs.size]) }.also { image.recycle() }
  }

  private fun distance(a: IntArray, b: IntArray): Int = a.indices.maxOf { i ->
    maxOf(abs((a[i] shr 16 and 255) - (b[i] shr 16 and 255)), abs((a[i] shr 8 and 255) - (b[i] shr 8 and 255)),
      abs((a[i] and 255) - (b[i] and 255)))
  }

  /** Quello che la pellicola protetta lascia passare fra il colore più pieno della pagina (224) e il nero. */
  private fun through() = (224 * (if (theme == ThemeMode.LIGHT) 1 - .92f else 1 - .76f)).roundToInt()

  private fun hex(p: IntArray) = "%06x".format(p[3] and 0xffffff)

  /**
   * Il gradino più alto fra due fotogrammi vicini nel vetro di chi resta, dal fotogramma [from] in poi. Nei primi
   * [PassingFrames] sotto il vetro scorre via il bordo di quello che esce: lì il gradino non può superare [passing], quello
   * che la pellicola lascia passare. Dopo, quando sparisce dall'albero, non deve cambiare niente ([Same]).
   */
  private fun follow(tag: String, from: Int = 0, passing: Int = through(), act: () -> Unit) {
    var before = glass()
    ui(act)
    val seen = mutableListOf(before)
    var worst = 0
    var at = 0
    var moving = 0
    for (i in 1..45) {
      frames(1)
      val now = glass()
      val step = distance(before, now)
      if (i <= from) Unit
      else if (i <= PassingFrames) moving = maxOf(moving, step)
      else if (step > worst) { worst = step; at = i }
      before = now
      seen += now
    }
    rest()
    // Anche il cambio di lato del vetro, che aspetta la sonda, finisce dentro la misura.
    val last = glass()
    if (distance(before, last) > worst) { worst = distance(before, last); at = 46 }
    val line = "AA1 $theme $kind $tag: gradino $worst al fotogramma $at, di passaggio $moving, " +
      seen.filterIndexed { i, _ -> i % 5 == 0 }.joinToString(" ") { hex(it) } + " fine ${hex(last)}"
    println(line)
    if (worst > Same || moving > passing) failures += line
  }

  /** Fogli arrivati o usciti (33 fotogrammi), e la sonda ha letto e girato il vetro. */
  private fun rest() {
    for (n in listOf(44, 30)) { frames(n); R39GlassLegibilityBench.capture(window).recycle() }
  }

  private fun reset() {
    ui { one = false; two = false; three = false }
    rest()
  }

  private fun open(vararg steps: () -> Unit) {
    reset()
    for (step in steps) { ui(step); rest() }
  }

  private fun orders(themes: List<ThemeMode>, all: Boolean) {
    scene()
    for (mode in themes) for (which in Kind.entries) {
      reset()
      ui { theme = mode; kind = which; below = Page; full = false }
      rest()
      open({ one = true }, { two = true })
      follow("chiude quello sotto") { one = false }
      // Il passaggio di un foglio al posto di un altro: si guarda da quando il nuovo è arrivato.
      open({ one = true })
      follow("uno al posto dell'altro", from = 24) { one = false; two = true }
      open({ one = true }, { two = true }, { three = true })
      follow("tre, escono i due sotto") { one = false; two = false }
      if (!all) continue
      open({ one = true }, { two = true })
      val still = glass()
      val back = compose.activity.onBackPressedDispatcher
      ui { back.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT)) }
      frames(2)
      follow("gesto predittivo", passing = Gesture) { back.dispatchOnBackProgressed(BackEventCompat(90f, 300f, .6f, BackEventCompat.EDGE_LEFT)) }
      follow("gesto annullato mentre quello sotto esce") { one = false; back.dispatchOnBackCancelled() }
      println("AA1 $mode $which dopo il gesto: ${distance(still, glass())}")
      open({ one = true }, { two = true }, { three = true })
      follow("tre, esce il primo") { one = false }
      follow("tre, esce il secondo") { two = false }
      open({ one = true }, { two = true }, { three = true })
      follow("tre, esce quello in mezzo") { two = false }
      follow("poi il primo") { one = false }
      ui { full = true }
      open({ one = true }, { two = true })
      follow("chiude la pagina sotto") { one = false }
      ui { full = false; below = Color(0xFF20A040) }
      open({ one = true }, { two = true })
      follow("colori diversi") { one = false }
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  @Test @Config(qualifiers = OrderTablet) fun tabletChiaro() = orders(listOf(ThemeMode.LIGHT), all = true)
  @Test @Config(qualifiers = OrderTablet) fun tabletScuro() = orders(listOf(ThemeMode.DARK), all = true)
  @Test @Config(qualifiers = OrderTablet) fun tabletAmoled() = orders(listOf(ThemeMode.AMOLED), all = false)
  @Test @Config(qualifiers = OrderPhone) fun telefono() = orders(listOf(ThemeMode.LIGHT, ThemeMode.DARK), all = false)

  /** Un foglio che esce e si riapre sopra quello arrivato nel frattempo si legge come se ci fosse nato. */
  @Test @Config(qualifiers = OrderTablet) fun riapertoMentreEsce() {
    scene()
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) for (which in Kind.entries) {
      reset()
      ui { theme = mode; kind = which }
      open({ three = true }, { two = true })
      val born = glass()
      open({ two = true })
      ui { two = false; three = true }
      frames(10)
      ui { two = true }
      rest()
      val line = "AA1 $mode $which riaperto mentre esce: ${hex(glass())} invece di ${hex(born)}"
      println(line)
      if (distance(born, glass()) > Same) failures += line
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  /** Con le animazioni spente: prima e dopo, senza un terzo aspetto in mezzo. */
  @Test @Config(qualifiers = OrderTablet) fun animazioniSpente() {
    still = true
    scene()
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.AMOLED)) for (which in Kind.entries) {
      reset()
      ui { theme = mode; kind = which; below = Color(0xFF20A040) }
      rest()
      for (swap in listOf(false, true)) {
        if (swap) open({ one = true }) else open({ one = true }, { two = true })
        val before = glass()
        ui { one = false; two = true }
        val seen = List(30) { frames(1); glass() }
        rest()
        val after = glass()
        // Il foglio nuovo compare in qualche fotogramma, quando il vetro ha letto il suo sfondo, come ogni foglio (M1c3).
        // Da lì in poi, e dal primo fotogramma per un foglio già aperto, ce n'è uno solo: quello giusto.
        val arrived = if (swap) 10 else 0
        val odd = seen.indices.firstOrNull { i ->
          i >= arrived && distance(seen[i], after) > Same && (swap || distance(seen[i], before) > Same)
        } ?: -1
        val changes = seen.drop(arrived).zipWithNext().count { (a, b) -> distance(a, b) > Same }
        val line = "AA1 spente $mode $which cambio=$swap: ${hex(before)} > " + seen.take(8).joinToString(" ") { hex(it) } +
          " > ${hex(after)}, fuori posto $odd, cambi $changes"
        println(line)
        if (odd >= 0 || changes > 1) failures += line
      }
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  /** AA-5 · Il foglio porta lo strato della registrazione solo se sopra c'è chi lo legge. */
  @Test @Config(qualifiers = OrderTablet) fun senzaLettoreNienteStrato() {
    scene()
    fun SemanticsNode.holds(title: String): Boolean =
      children.any { it.config.getOrNull(SemanticsProperties.PaneTitle) == title || it.holds(title) }
    fun recorded(title: String) = R39MG24MorphMenuBench.allNodes(compose).filter { it.holds(title) }
      .count { node -> node.layoutInfo.getModifierInfo().any { it.modifier.javaClass.simpleName == "LayerBackdropElement" } }
    open({ one = true })
    assertEquals("un foglio solo", 0, recorded("Sotto"))
    open({ one = true }, { two = true })
    assertEquals("sotto un altro foglio", 1, recorded("Sotto"))
    assertEquals("quello in cima", 0, recorded("Sopra 260"))
    ui { two = false }
    rest()
    assertEquals("di nuovo solo", 0, recorded("Sotto"))
  }

  private companion object {
    val Page = Color(0xFFE08020)

    /** A cose ferme: l'arrotondamento dei colori, e il velo che finisce di schiarirsi. */
    const val Same = 3

    /** Il gesto solleva il foglio di colpo da 0 a 0,6: il velo sotto si schiarisce in un fotogramma. */
    const val Gesture = 8

    /** I fotogrammi in cui il foglio che esce passa ancora sotto il vetro. La sua uscita ne dura 33. */
    const val PassingFrames = 20
  }
}
