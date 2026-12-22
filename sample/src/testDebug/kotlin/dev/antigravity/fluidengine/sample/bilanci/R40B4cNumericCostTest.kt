package dev.antigravity.fluidengine.sample.bilanci

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.ui.fluid.FluidNumericText
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "it-w411dp-h891dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class, CountingRenderNode::class],
)
class R40B4cNumericCostTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @OptIn(ExperimentalComposeRuntimeApi::class)
  @Test
  fun unNumeroFermoCostaComeUnTestoAncheDopoIlCambio() {
    compose.mainClock.autoAdvance = false
    val harness = BalanceHarness(compose)
    val changed = mutableStateOf(false)
    val ink = mutableStateOf(Color.Black)
    harness.install().use {
      // Monta prima la finestra, così i suoi layer non entrano nel conto del primo testo.
      harness.show {}
      repeat(12) { harness.frame() }

      fun recordings(frames: Int): Int {
        GlassFactoryCounters.takeRecordings()
        repeat(frames) { harness.frame() }
        return GlassFactoryCounters.takeRecordings().sumOf { it.count }
      }

      fun idle() {
        assertFalse("fotogrammi in attesa", Recomposer.runningRecomposers.value.any { it.hasPendingWork })
        assertEquals("registrazioni a riposo", 0, recordings(125))
      }

      fun mount(numeric: Boolean): Long {
        val before = GlassFactoryCounters.snapshot()
        harness.show {
          val label = if (changed.value) "12,8 GB" else "12,5 GB"
          if (numeric) {
            FluidNumericText(label, if (changed.value) 12.8 else 12.5, color = ink.value)
          } else {
            Text(label, style = FluidTextStyles.numeric, color = ink.value)
          }
        }
        repeat(8) { harness.frame() }
        idle()
        return (GlassFactoryCounters.snapshot() - before).layers
      }

      // Un cambio di colore rivela anche un eventuale layer rimasto dopo lo scorrimento.
      fun repaint(): Int {
        compose.runOnUiThread { ink.value = if (ink.value == Color.Black) Color.Blue else Color.Black }
        return recordings(4)
      }

      val text = mount(false)
      val plainDraw = repaint()
      harness.clear()
      repeat(8) { harness.frame() }
      val number = mount(true)
      compose.runOnUiThread { changed.value = true }
      val moving = recordings(64)
      idle()
      val settledDraw = repaint()
      println("Ridisegno Text=$plainDraw numero assestato=$settledDraw")
      println("RenderNode Text=$text FluidNumericText=$number, registrazioni durante il cambio=$moving")
      assertTrue("il cambio deve scorrere", moving > 1)
      assertEquals("layer creati da fermo", text, number)
      assertEquals("registrazioni dopo il cambio", plainDraw, settledDraw)
    }
  }
}
