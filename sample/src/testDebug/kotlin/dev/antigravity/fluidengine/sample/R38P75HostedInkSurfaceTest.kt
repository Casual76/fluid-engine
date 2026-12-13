@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.GlassAdaptiveState
import dev.antigravity.fluidengine.ui.fluid.LocalGlassAdaptiveHost
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeState
import dev.antigravity.fluidengine.ui.glass.field.LocalGlassProbeShared
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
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
 * R38 · P-75 · **La lastra vera**, non solo la regola: un `FluidGlassIconButton` (la lastra `glassLiquidSurface` col
 * patto dell'inchiostro) ospitato da un vetro adattivo (`LocalGlassAdaptiveHost`), quindi con la sonda spenta e il patto
 * sciolto dalla prima composizione. Le letture gli arrivano lo stesso dalla misura condivisa (`LocalGlassProbeShared`,
 * come per i vetri di un foglio che sale): lo stato della lastra gira sul lato scuro, il contenuto slegato non lo annota
 * mai, e prima del rimedio la lastra disegnava il suo segno con alfa zero, per sempre. È il meccanismo dei vetri
 * ospitati o annidati col patto sciolto; il «+» di PampAI (non annidato) e la «×» di `FluidNotification` (M-150) non
 * sono questo caso e restano da guardare sul dispositivo.
 *
 * La misura: il centro del tasto, dove il segno è un quadrato nero, a pixel (lo shader vero col renderer di Robolectric,
 * come [F8p127ScrollEdgeBlurTest]).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "w400dp-h800dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class],
)
class R38P75HostedInkSurfaceTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var probe: GlassProbeState
  private var lens: Rect = Rect.Zero

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun frames(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
    }
    compose.waitForIdle()
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    var image: Bitmap? = null
    repeat(2) {
      val copy = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
      var result = -1
      compose.runOnUiThread { PixelCopy.request(window, copy, { result = it }, Handler(Looper.getMainLooper())) }
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
      image = copy
    }
    return checkNotNull(image)
  }

  /** La luma media del quadrato centrale del tasto (8 × 8 px): il segno nero, se si disegna. */
  private fun markLuma(): Int {
    val image = capture()
    val cx = lens.center.x.toInt()
    val cy = lens.center.y.toInt()
    var sum = 0
    var n = 0
    for (y in cy - 4 until cy + 4) for (x in cx - 4 until cx + 4) {
      val p = image.getPixel(x, y)
      sum += (android.graphics.Color.red(p) * 299 + android.graphics.Color.green(p) * 587 +
        android.graphics.Color.blue(p) * 114) / 1000
      n++
    }
    return sum / n
  }

  /** Una lettura scura uniforme, come la sonda la consegnerebbe sopra una foto scura. */
  private fun darkReading() {
    compose.runOnUiThread {
      probe.publish(
        SystemClock.uptimeMillis(),
        GlassBackdropStats(
          luminance = 0.05f, variance = 0f, gradientEnergy = 0f, red = 0.05f, green = 0.05f, blue = 0.05f, coverage = 1f,
        ),
      )
    }
    frames(6)
  }

  @Test fun unTastoOspitatoColPattoScioltoNonPerdeIlSegnoQuandoLoStatoGira() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val host = remember { GlassAdaptiveState() }
        probe = remember { GlassProbeState(initialDark = false) }
        FluidScreen(
          title = "Ospite",
          overlay = { backdrop ->
            CompositionLocalProvider(
              LocalGlassBackdrop provides backdrop,
              LocalGlassAdaptiveHost provides host,
              LocalGlassProbeShared provides probe,
            ) {
              FluidGlassIconButton(
                onClick = {},
                modifier = Modifier.align(Alignment.Center).onGloballyPositioned { lens = it.boundsInWindow() },
              ) {
                Box(Modifier.size(20.dp).background(Color.Black))
              }
            }
          },
        ) {
          items(20) { Box(Modifier.fillMaxWidth().height(64.dp).padding(4.dp).background(Color.White)) }
        }
      }
    }
    frames(40)
    val before = markLuma()
    assertTrue("prima di ogni lettura il segno nero si vede (luma $before)", before < 80)
    repeat(4) { darkReading() }
    frames(80)
    val after = markLuma()
    println("R38 P-75 lastra ospitata: segno prima=$before dopo il giro=$after lente=$lens letture=${probe.readings}")
    assertTrue("lo stato della lastra ha ricevuto le letture: ${probe.readings}", probe.readings >= 4)
    assertTrue("col patto sciolto il segno non deve sparire quando lo stato gira (luma $after)", after < 80)
  }
}
