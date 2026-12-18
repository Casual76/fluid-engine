@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScope
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.WindowedBackdropEffects
import dev.antigravity.fluidengine.ui.glass.backdrop.drawBackdrop
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import java.time.Duration
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39-AE · Una cattura rigiocata sta dove è stata registrata. Il nodo del vetro, da solo: la prima cattura entra, poi il
 * margine o la zona cambiano col registro pieno e il vetro in moto, quindi la cattura nuova è negata e si rigioca la
 * vecchia. La riga nera della pagina e il bordo della sagoma (nel filtro) devono restare al loro pixel, sullo schermo e
 * nell'export. Prima della correzione la pagina si spostava della differenza.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w700dp-h1400dp-mdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AERigiocaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var held: AutoCloseable? = null
  private var moving by mutableStateOf(true)
  private var inset by mutableFloatStateOf(0f)
  private var zone by mutableStateOf<IntRect?>(null)

  @After fun stop() {
    held?.close()
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun frame(): Bitmap {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    return R39GlassLegibilityBench.capture(compose.activity.window)
  }

  /** La pagina è bianca con una riga nera da 300 a 310; il filtro lascia passare solo il quadrato da 100 a 500. */
  private fun scene() {
    val build: BackdropEffectScope.() -> Unit = {
      val shader = RuntimeShader("""
        uniform shader content;
        uniform float o;
        uniform float s;
        half4 main(float2 p) {
          float2 q = (p - o) / s;
          return q.x > 100.0 && q.x < 500.0 && q.y > 100.0 && q.y < 500.0 ? content.eval(p) : half4(0.0);
        }""")
      padding = inset
      shader.setFloatUniform("o", inset)
      shader.setFloatUniform("s", density)
      renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val page = rememberGlassBackdrop()
      val exported = rememberGlassBackdrop()
      val layer = checkNotNull(exported.layerBackdrop)
      SideEffect { layer.onDemand = false }
      val effects = remember { WindowedBackdropEffects(1f, null, { _, _ -> zone }, build) }
      Column(Modifier.fillMaxSize().background(Color.Red)) {
        Box(Modifier.size(600.dp)) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.White).drawBehind {
            drawRect(Color.Black, Offset(300f, 0f), Size(10f, size.height))
          })
          Box(Modifier.fillMaxSize().background(Color.Red))
          Box(Modifier.fillMaxSize().drawBackdrop(
            backdrop = page.backdrop, shape = { RectangleShape }, effects = effects, highlight = null, shadow = null,
            innerShadow = null, exportedBackdrop = layer, frozen = { moving }, heldWhileMoving = { false },
          ))
        }
        Box(Modifier.size(600.dp).drawBehind { drawLayer(layer.graphicsLayer) })
      }
    }
    repeat(4) { frame().recycle() }
  }

  private fun fill() {
    val budget = FluidGlassResources.get(compose.activity).budget
    val glass = budget.usage(FluidMemoryCategory.GLASS)
    held = budget.tryReserve(FluidMemoryCategory.GLASS, glass.limitBytes - glass.usedBytes)
  }

  /** Dove cambia colore la riga [y] (rosso, bianco, nero): il bordo sinistro della sagoma, la riga nera, il bordo destro. */
  private fun edges(image: Bitmap, y: Int): List<Int> {
    fun kind(x: Int): Int {
      val pixel = image.getPixel(x, y)
      return if (pixel shr 16 and 255 < 128) 0 else if (pixel shr 8 and 255 < 128) 1 else 2
    }
    return (1 until 600).filter { kind(it) != kind(it - 1) }
  }

  private fun check(label: String) {
    val still = listOf(100, 300, 310, 500)
    val wrong = mutableListOf<String>()
    repeat(3) {
      val image = frame()
      for ((place, y) in listOf("schermo" to 250, "export" to 850)) {
        val found = edges(image, y)
        println("AE | $label $it $place $found")
        // Due pixel: la cattura può stare a scala ridotta.
        if (found.size != 4 || found.zip(still).any { (a, b) -> abs(a - b) > 2 }) wrong += "$label $it, $place: $found"
      }
      image.recycle()
    }
    assertTrue("attesi $still: $wrong", wrong.isEmpty())
  }

  @Test fun ilMargineCambiaMentreLaCatturaAspetta() {
    scene()
    check("prima")
    fill()
    inset = 30f
    check("margine nuovo, negata")
    held?.close()
    held = null
    // Da fermo il nodo risale alla sua scala.
    moving = false
    repeat(80) { frame().recycle() }
    check("margine nuovo, ammessa")
  }

  @Test fun laZonaCambiaMentreLaCatturaAspetta() {
    zone = IntRect(0, 0, 592, 592)
    scene()
    check("prima")
    fill()
    zone = IntRect(16, 32, 592, 592)
    check("zona nuova, negata")
  }
}
