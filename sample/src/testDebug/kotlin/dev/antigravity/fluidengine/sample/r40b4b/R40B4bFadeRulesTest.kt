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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.fluidAiDimmed
import dev.antigravity.fluidengine.aiui.fluidAiLit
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
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.wear.fluidWearLit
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

/**
 * R40-B4b · Le regole della dissolvenza dei controlli spenti (N. 5) trovate mancanti dalla revisione del secondo giro:
 *  - lo stepper che si spegne col dito giu' smette di contare, lo dice a TalkBack, e i suoi segni sfumano con la capsula;
 *  - una riga nuova di una lista pigra, nel nodo di una di prima, nasce gia' con la sua opacita';
 *  - il movimento ridotto acceso a meta' chiude anche la dissolvenza gia' partita.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w340dp-h420dp-xhdpi", application = CV05S25::class, shadows = [GlassBenchHeap::class])
class R40B4bFadeRulesTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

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
    mode: ThemeMode, bg: Color, reduced: Boolean = false, body: @Composable (FluidGlassNamespace) -> Unit, run: () -> Unit,
  ) {
    val diag = FluidGlassDiagnostics
    val warm = diag.warmUpEnabled
    var shaders: CV05GroupShaders? = null
    try {
      diag.resetForTesting()
      diag.forceShaderVerdictsForTesting(true)
      diag.warmUpEnabled = false
      diag.enabled = true
      FluidGlassContainerDiagnostics.resetForTesting()
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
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
      diag.resetForTesting()
      diag.warmUpEnabled = warm
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassContainerDiagnostics.resetForTesting()
    }
  }

  private fun Modifier.at(key: String) = onGloballyPositioned { bounds[key] = it.boundsInWindow() }

  /** Il grigio al centro di [key]: 0 il quadrato nero pieno, 158 al 38%. */
  private fun gray(b: Bitmap, key: String): Int {
    val r = bounds.getValue(key)
    return b.getPixel(r.center.x.roundToInt(), r.center.y.roundToInt()) and 255
  }

  private var value by mutableStateOf(1)

  /** Tiene giu' il «+», spegne lo stepper senza alzare il dito, lo riaccende: il valore non si muove piu'. */
  private fun held(glass: Boolean) {
    on = true
    bench(ThemeMode.LIGHT, Color.White, body = {
      val stepper: @Composable () -> Unit = {
        FluidStepper(value, { value = it }, Modifier.testTag("s"), enabled = on, label = "Copie")
      }
      if (glass) stepper() else CompositionLocalProvider(LocalGlassBackdrop provides null) { stepper() }
    }) {
      val node = compose.onNodeWithTag("s")
      node.performTouchInput { down(Offset(width * 0.8f, height / 2f)) }
      repeat(65) { step() }
      val before = value
      assertTrue("prima conta: $before", before >= 4)
      on = false
      repeat(62) { step() }
      val off = value
      on = true
      repeat(62) { step() }
      val again = value
      node.performTouchInput { up() }
      repeat(16) { step() }
      println("B4B stepper tenuto vetro=$glass prima=$before spento=$off riacceso=$again alzato=$value")
      assertEquals("spento conta ancora", before, off)
      assertEquals("riacceso sotto lo stesso dito riparte", before, again)
      assertEquals("il dito che si alza fa un passo", before, value)
    }
  }

  @Test fun `lo stepper di vetro spento col dito giu' smette subito`() = held(glass = true)

  @Test fun `lo stepper opaco spento col dito giu' smette subito`() = held(glass = false)

  @Test fun `lo stepper spento lo dice a TalkBack dal primo fotogramma`() {
    on = true
    bench(ThemeMode.LIGHT, Color.White, body = { FluidStepper(4, {}, enabled = on, label = "Copie") }) {
      compose.onNodeWithContentDescription("Copie").assertIsEnabled()
      on = false
      step()
      compose.onNodeWithContentDescription("Copie").assertIsNotEnabled()
      on = true
      step()
      compose.onNodeWithContentDescription("Copie").assertIsEnabled()
    }
  }

  @Test fun `i segni dello stepper sfumano con la capsula`() {
    on = true
    val seen = ArrayList<Int>()
    bench(ThemeMode.LIGHT, Color.White, body = { FluidStepper(3, {}, Modifier.at("s"), enabled = on, label = "Copie") }) {
      val r = bounds.getValue("s")
      for (i in 0 until 34) {
        if (i == 1) on = false
        if (i == 17) on = true
        val b = shot()
        // Il quadrato del «+»: quanto stacca il segno dalla capsula.
        val p = (-12..12).flatMap { y ->
          (-12..12).map { x -> b.getPixel((r.center.x + r.width * 0.25f).roundToInt() + x, r.center.y.roundToInt() + y) and 255 }
        }
        seen += p.max() - p.min()
        b.recycle()
      }
    }
    println("B4B segni dello stepper | " + seen.joinToString(" "))
    val worst = seen.zipWithNext().maxOf { (a, b) -> abs(a - b) }
    assertTrue("i segni scattano di $worst livelli su ${seen.first()}", worst <= seen.first() * 0.2f)
    assertTrue("spento il segno resta quello di sempre: ${seen[16]}", seen[16] in 35..60)
    assertEquals("riacceso", seen.first().toFloat(), seen.last().toFloat(), 3f)
  }

  /** Una lista alta una riga: due accese, due spente, e cosi' via. Ogni riga nuova dev'essere subito com'e', e restarci. */
  private fun recycled(name: String, dimmed: Modifier.(Boolean) -> Modifier) {
    val list = LazyListState()
    var flipped by mutableStateOf(-1)
    bench(ThemeMode.LIGHT, Color.White, body = {
      LazyColumn(state = list, modifier = Modifier.size(60.dp)) {
        items(30, key = { it }) { i ->
          Box(Modifier.size(60.dp).at("riga").dimmed((i % 4 < 2) != (i == flipped)).background(Color.Black))
        }
      }
    }) {
      val rows = ArrayList<Pair<Int, List<Int>>>()
      repeat(12) { turn ->
        if (turn > 0) list.dispatchRawDelta(120f)
        rows += list.firstVisibleItemIndex to List(14) { shot().let { b -> gray(b, "riga").also { b.recycle() } } }
      }
      println("B4B righe riusate $name | " + rows.joinToString(" ") { (i, seen) -> "$i:${seen.min()}-${seen.max()}" })
      // Una riga riusata che cambia davvero, invece, sfuma come sempre.
      flipped = rows.last().first
      val flip = List(14) { shot().let { b -> gray(b, "riga").also { b.recycle() } } }
      println("B4B riga che cambia $name | " + flip.joinToString(" "))
      for ((index, seen) in rows) {
        val expected = if (index % 4 < 2) 0 else 158
        assertTrue("$name: la riga $index nasce con l'opacita' di un'altra: $seen", seen.all { abs(it - expected) <= 3 })
      }
      assertTrue("$name: la riga che cambia non sfuma: $flip", flip.count { it in 10..148 } >= 5)
    }
  }

  @Test fun `una riga riusata nasce con la sua opacita'`() = recycled("fluidDimmed") { fluidDimmed(it, 0.38f) }

  @Test fun `una riga riusata nasce con la sua opacita', nella sagoma`() =
    recycled("fluidDimmedInShape") { fluidDimmedInShape(it, 0.38f, RectangleShape) }

  @Test fun `una riga riusata nasce con la sua opacita', in engine-ai-ui`() =
    recycled("fluidAiDimmed") { fluidAiDimmed(it, 0.38f) }

  /** Il movimento ridotto si accende a meta' di una dissolvenza: dal fotogramma dopo e' finita. */
  private fun cut(name: String, dimmed: @Composable Modifier.(Boolean) -> Modifier) {
    on = true
    var reduced by mutableStateOf(false)
    bench(ThemeMode.LIGHT, Color.White, body = {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f)) {
        Box(Modifier.size(60.dp).at("q").dimmed(on).background(Color.Black))
      }
    }) {
      val seen = ArrayList<Int>()
      on = false
      repeat(12) { i ->
        if (i == 5) reduced = true
        val b = shot()
        seen += gray(b, "q")
        b.recycle()
      }
      println("B4B movimento ridotto a meta' $name | " + seen.joinToString(" "))
      assertTrue("$name: a meta' non era in cammino: $seen", seen[4] in 20..140)
      assertTrue("$name: continua a sfumare: $seen", seen.drop(6).all { abs(it - 158) <= 3 })
    }
  }

  @Test fun `il movimento ridotto acceso a meta' chiude la dissolvenza`() = cut("fluidDimmed") { fluidDimmed(it, 0.38f) }

  @Test fun `il movimento ridotto acceso a meta' chiude la dissolvenza di chi legge la luce`() = cut("fluidDimDriver") {
    val dim = rememberFluidDim(it, 0.38f)
    fluidDimDriver(dim, it).fluidDimmed(dim)
  }

  @Test fun `il movimento ridotto acceso a meta' chiude la dissolvenza letta in composizione`() = cut("fluidEnabledAmount") {
    alpha(0.38f + 0.62f * fluidEnabledAmount(it))
  }

  @Test fun `il movimento ridotto acceso a meta' chiude la dissolvenza, in engine-ai-ui`() =
    cut("fluidAiDimmed") { fluidAiDimmed(it, 0.38f) }

  /**
   * Il movimento ridotto acceso e tolto in fretta a meta' di una dissolvenza: il controllo e' gia' arrivato, e quando il
   * movimento torna non riprende niente. Tutti i modi con cui l'engine sfuma, telefono, AI e orologio.
   */
  @Test fun `il movimento ridotto acceso e tolto in fretta non riaccende niente`() {
    val ways = listOf("fluidDimmed", "fluidAiDimmed", "fluidDimDriver", "fluidEnabledAmount", "fluidAiLit", "fluidWearLit")
    var reduced by mutableStateOf(false)
    val wrong = ArrayList<String>()
    on = true
    bench(ThemeMode.LIGHT, Color.White, body = {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f)) {
        Column {
          for (way in ways) {
            val dimmed = when (way) {
              "fluidDimmed" -> Modifier.fluidDimmed(on, 0.38f)
              "fluidAiDimmed" -> Modifier.fluidAiDimmed(on, 0.38f)
              "fluidDimDriver" -> rememberFluidDim(on, 0.38f).let { Modifier.fluidDimDriver(it, on).fluidDimmed(it) }
              "fluidEnabledAmount" -> Modifier.alpha(0.38f + 0.62f * fluidEnabledAmount(on))
              "fluidAiLit" -> Modifier.alpha(0.38f + 0.62f * fluidAiLit(on).value)
              else -> Modifier.alpha(0.38f + 0.62f * fluidWearLit(on).value)
            }
            Box(Modifier.size(40.dp).at(way).then(dimmed).background(Color.Black))
          }
        }
      }
    }) {
      // Verso lo spento e verso l'acceso; il movimento ridotto dura uno, tre o sei fotogrammi.
      for (target in listOf(false, true)) for ((from, to) in listOf(4 to 7, 4 to 5, 3 to 9)) {
        on = !target
        repeat(20) { step() }
        on = target
        val seen = ways.associateWith { ArrayList<Int>() }
        for (i in 0 until 18) {
          if (i == from) reduced = true
          if (i == to) reduced = false
          val b = shot()
          for (way in ways) seen.getValue(way) += gray(b, way)
          b.recycle()
        }
        val end = if (target) 0 else 158
        for ((way, values) in seen) {
          println("B4B movimento ridotto a colpi $way acceso=$target $from-$to | " + values.joinToString(" "))
          if (values.drop(from + 1).any { abs(it - end) > 3 }) wrong += "$way acceso=$target $from-$to: $values"
        }
      }
    }
    assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
  }
}
