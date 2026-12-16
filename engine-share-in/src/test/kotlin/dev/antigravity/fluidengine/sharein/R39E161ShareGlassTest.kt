package dev.antigravity.fluidengine.sharein

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.function.Consumer
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h700dp-land-xhdpi")
class R39E161ShareGlassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun filmAloneLimitsBlackOnWhiteEvenWhenAndroidDoesNotBlur() {
    // Massimo salto di un canale fra inchiostro nero e carta bianca, anche senza il contributo del vetro.
    for (fill in listOf(FluidShareInFrostedFill, FluidShareInSolidFill)) {
      val contrast = 255f * (1f - 0.23f) * (1f - fill)
      assertTrue("salto residuo $contrast su 255", contrast <= 10f)
    }
  }

  @Test fun toggleWithoutReopeningAndReleaseListener() {
    val activity = compose.activity
    compose.runOnIdle { FluidShareInWindow.install(activity) }
    var listener: Consumer<Boolean>? = null
    val wm = object : WindowManager by activity.windowManager {
      override fun isCrossWindowBlurEnabled() = false
      override fun addCrossWindowBlurEnabledListener(callback: Consumer<Boolean>) {
        listener = callback
        callback.accept(false)
      }
      override fun removeCrossWindowBlurEnabledListener(callback: Consumer<Boolean>) {
        assertSame(listener, callback)
        listener = null
      }
    }
    val context = object : ContextWrapper(activity) {
      override fun getSystemService(name: String): Any? = if (name == Context.WINDOW_SERVICE) wm else super.getSystemService(name)
    }
    var open by mutableStateOf(true)
    var paper by mutableStateOf(Color.White)
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Text("Prova", null)
      phase = FluidShareInPhase.Ready
    }
    compose.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        Box(Modifier.fillMaxSize().background(paper)) {
          CompositionLocalProvider(LocalContext provides context) {
            if (open) FluidShareInSheet(state, emptyList(), { _, _ -> }, {}, "Archivio")
          }
        }
      }
    }
    fun profile(background: Color): List<Float> {
      compose.runOnIdle { paper = background }
      compose.waitForIdle()
      // Come nel banco FY-82. captureToImage attende il disegno su una superficie reale.
      val view = activity.window.decorView
      val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
      try {
        var result = -1
        PixelCopy.request(activity.window, image, { result = it }, Handler(Looper.getMainLooper()))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PixelCopy.SUCCESS, result)
        // Ultimi 22 dp senza testo. Una fascia produrrebbe uno stacco orizzontale,
        // distinto dalla sfumatura del materiale. Media su 65 colonne al centro.
        return (1..44).map { offset ->
          (-32..32).sumOf { dx ->
            android.graphics.Color.red(image.getPixel(image.width / 2 + dx, image.height - offset))
          } / 65f
        }
      } finally {
        image.recycle()
      }
    }
    compose.waitForIdle()
    assertNotNull(listener)
    val profiles = listOf(false, true, false).map { enabled ->
      compose.runOnIdle { listener!!.accept(enabled) }
      val white = profile(Color.White)
      val black = profile(Color.Black)
      val delta = white.zip(black) { a, b -> abs(a - b) }.max()
      val edge = listOf(white, black).maxOf { line -> line.zipWithNext { a, b -> abs(a - b) }.max() }
      println("E-161 · sfocatura $enabled, contrasto residuo $delta su 255, salto fra righe $edge")
      assertFalse(activity.window.isNavigationBarContrastEnforced)
      assertTrue(activity.window.attributes.blurBehindRadius > 0)
      Triple(delta, edge, white)
    }
    profiles.forEach { (delta, edge, white) ->
      assertTrue("contrasto residuo $delta", delta <= 11f)
      assertTrue("stacco orizzontale $edge, profilo $white", edge < 6f)
    }
    assertTrue("il segnale cambia il riempimento a finestra aperta", profiles[1].first > profiles[0].first)
    assertEquals("ritorno al riempimento di partenza", profiles.first().first, profiles.last().first, 1f)
    compose.runOnIdle { open = false }
    compose.waitForIdle()
    assertNull(listener)
  }
}
