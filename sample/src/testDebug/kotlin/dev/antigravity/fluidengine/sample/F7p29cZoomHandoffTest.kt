@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.fluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidPageTransition
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F7.29c (D5) · Il passaggio di consegne dello zoom si decide **prima** del disegno.
 *
 * Nel primo fotogramma in cui la pagina che arriva si disegna, la sorgente (la card) si nasconde e la pagina è posata.
 * Fino a F7.29c lo decideva il disegno della pagina stessa, a metà disegno: la card e la pagina erano già state lette
 * con la sorgente visibile, e un'applicazione delle scritture a metà disegno (un osservatore che parte, uno stato derivato
 * che si ricalcola) le faceva registrare di nuovo nello stesso fotogramma. Ora lo decide il posizionamento della pagina,
 * con le stesse condizioni del disegno: il primo disegno trova già la sorgente nascosta.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h600dp-mdpi")
class F7p29cZoomHandoffTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun ilPrimoDisegnoDellaPaginaCheArrivaTrovaLaSorgenteGiaNascosta() {
    var stack by mutableStateOf(listOf(0))
    var firstDrawSawHidden: Boolean? = null
    var source: FluidTransitionSource? = null
    compose.setContent {
      val ns = rememberFluidGlassNamespace()
      val card = remember(ns) { FluidTransitionSource("card", ns) }
      source = card
      FluidPageHost(stack, onBack = { stack = listOf(0) }, pageColor = Color.Gray,
        transition = { if (it == 1) FluidPageTransition.Expand else FluidPageTransition.Slide },
        zoomSource = { if (it == 1) card else null }) { key ->
        if (key == 0) {
          Box(Modifier.offset(20.dp, 150.dp).size(100.dp, 90.dp).fluidTransitionSource("card", ns, RectangleShape)
            .background(Color.Green))
        } else {
          Box(Modifier.fillMaxSize().drawBehind {
            if (firstDrawSawHidden == null) firstDrawSawHidden = source?.isHidden
          }.background(Color.Blue))
        }
      }
    }
    draw()
    compose.mainClock.autoAdvance = false
    compose.runOnIdle { stack = listOf(0, 1) }
    repeat(8) {
      compose.mainClock.advanceTimeByFrame()
      draw()
    }
    assertEquals("il primo disegno della pagina che arriva trova la card già nascosta", true, firstDrawSawHidden)
    compose.mainClock.autoAdvance = true
  }

  /** Un fotogramma disegnato davvero (la finestra in una bitmap), come `ZoomFirstDrawTest`. */
  private fun draw() {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(window, bitmap, { assertEquals(PixelCopy.SUCCESS, it) }, Handler(Looper.getMainLooper()))
    }
    bitmap.recycle()
  }
}
