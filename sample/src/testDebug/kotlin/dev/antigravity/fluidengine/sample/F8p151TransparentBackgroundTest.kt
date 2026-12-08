@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeSide
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeStrip
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeStyle
import dev.antigravity.fluidengine.ui.fluid.FluidSheet
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScrollEdgeShade
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.LocalGlassPaintedPanel
import dev.antigravity.fluidengine.ui.glass.field.glassPaintedPanelBody
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.fluidOpaqueSurface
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
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "w400dp-h800dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class],
)
class F8p151TransparentBackgroundTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  // R36 · Il registro dei fotogrammi si legge una volta per JVM (`GlassFrameDiagnostics.enabled`, pigro): se una classe
  // prima di questa disegnava un vetro col registro spento, restava spento e la striscia non diceva il suo velo («Required
  // value was null» secondo l'ordine delle classi). Come `FluidActivityBarStaysTest`, la prova lo accende per sé e poi lo
  // rimette com'era.
  private lateinit var frameLog: Lazy<Boolean>
  private var previousFrameLog: Any? = null

  @Before fun start() {
    ShadowLog.setLoggable(FrameTag, Log.VERBOSE)
    frameLog = ReflectionHelpers.getStaticField(GlassFrameDiagnostics::class.java, "enabled\$delegate")
    previousFrameLog = ReflectionHelpers.getField(frameLog, "_value")
    ReflectionHelpers.setField(frameLog, "_value", true)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    ReflectionHelpers.setField(frameLog, "_value", previousFrameLog)
    ShadowLog.setLoggable(FrameTag, Log.INFO)
    FluidGlassDiagnostics.resetForTesting()
  }

  @Test fun ilVeloChiaroNonAnnerisceLaStriscia() = assertLightStrip()

  @Test fun unColoreEsplicitoTraslucidoUsaIlFondoDelTema() =
    assertLightStrip(color = Color.Red.copy(alpha = 0.25f))

  @Test fun unVeloDinamicoTrasparenteUsaIlColoreEsplicitoOpaco() =
    assertLightStrip(color = Color.White, veil = { Color.Transparent })

  @Test fun ilVeloScuroARiposoUsaIlFondoScuroOpaco() {
    var expected = Color.Unspecified
    var actual = Color.Unspecified
    compose.setContent {
      transparentTheme(ThemeMode.DARK) { ground ->
        val shade = rememberFluidScrollEdgeShade(rememberGlassBackdrop())
        SideEffect {
          expected = ground
          actual = checkNotNull(shade.veil)()
        }
      }
    }
    compose.runOnIdle {
      println("F8.151 velo scuro: $actual, atteso $expected")
      assertEquals(expected, actual)
      assertEquals(1f, actual.alpha, 0f)
      assertTrue(actual.luminance() < 0.05f)
    }
  }

  @Suppress("DEPRECATION")
  @OptIn(ExperimentalMaterial3Api::class)
  @Test fun ilFoglioDipintoHaUnPannelloChiaroOpaco() {
    var panel: Color? = null
    var expected = Color.Unspecified
    compose.setContent {
      transparentTheme { ground ->
        FluidSheet(onDismissRequest = {}) {
          val body = LocalGlassPaintedPanel.current
          SideEffect {
            expected = glassPaintedPanelBody(ground, darkSide = false)
            panel = body
          }
          Spacer(Modifier.height(96.dp))
        }
      }
    }
    compose.runOnIdle {
      val body = checkNotNull(panel) { "Il foglio non ha composto il pannello dipinto" }
      println("F8.151 pannello: $body, atteso $expected, luminanza ${body.luminance()}")
      assertEquals(1f, body.alpha, 0f)
      assertTrue("Pannello troppo scuro: $body", body.luminance() > 0.70f)
      assertEquals(expected, body)
    }
  }

  @Test fun laSuperficiePerIlContrastoComponeLaTintaSulFondoChiaro() {
    val tint = Color.Blue.copy(alpha = 0.25f)
    var expected = Color.Unspecified
    var actual = Color.Unspecified
    compose.setContent {
      transparentTheme { ground ->
        val surface = fluidOpaqueSurface(tint)
        SideEffect {
          expected = tint.compositeOver(ground)
          actual = surface
        }
      }
    }
    compose.runOnIdle {
      println("F8.151 superficie di contrasto: $actual, attesa $expected")
      assertEquals(expected, actual)
      assertEquals(1f, actual.alpha, 0f)
    }
  }

  @Test fun senzaFluidThemeSiUsaIlFondoNeutroDelLato() {
    var light = Color.Unspecified
    var dark = Color.Unspecified
    compose.setContent {
      MaterialTheme(colorScheme = lightColorScheme(background = Color.Transparent)) {
        val surface = fluidOpaqueSurface(Color.Transparent)
        SideEffect { light = surface }
      }
      MaterialTheme(colorScheme = darkColorScheme(background = Color.Transparent)) {
        val surface = fluidOpaqueSurface(Color.Transparent)
        SideEffect { dark = surface }
      }
    }
    compose.runOnIdle {
      assertEquals(Color(0xFFF2F2F7), light)
      assertEquals(Color(0xFF0D0D0F), dark)
    }
  }

  @Test fun loSfondoSottoFluidScreenRestaVisibile() {
    val parentGround = Color(0xFF3A85B6)
    compose.setContent {
      transparentTheme {
        Box(Modifier.fillMaxSize().background(parentGround)) {
          FluidScreen(title = "Sfondo") {}
        }
      }
    }
    val image = capture()
    assertEquals(parentGround.toArgb(), image.getPixel(image.width / 2, image.height / 2))
  }

  private fun assertLightStrip(color: Color = Color.Unspecified, veil: (() -> Color)? = null) {
    var expected = Color.Unspecified
    compose.mainClock.autoAdvance = false
    compose.setContent {
      transparentTheme { ground ->
        SideEffect { expected = if (color.alpha >= 1f) color else ground }
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color(0xFFDFDFDF)))
          FluidScrollEdgeStrip(
            backdrop = backdrop,
            edge = FluidScrollEdgeSide.Top,
            height = 60.dp,
            modifier = Modifier,
            style = FluidScrollEdgeStyle.Soft,
            exports = null,
            intensity = { 1f },
            controlHeight = 46.dp,
            color = color,
            darkContent = { 0f },
            split = { null },
            veil = veil,
          )
        }
      }
    }
    repeat(20) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
    }
    val image = capture()
    val top = Color(image.getPixel(image.width / 2, 16))
    val page = Color(image.getPixel(image.width / 2, image.height / 2))
    val logged = ShadowLog.getLogsForTag(FrameTag).lastOrNull { "kind=scrollEdge " in it.msg }
    val argb = Regex("veil=#([0-9a-f]+)").find(checkNotNull(logged).msg)?.groupValues?.get(1)
    val resolved = Color(checkNotNull(argb).toLong(16).toInt())
    println("F8.151 striscia: velo $resolved, atteso $expected, bordo $top, pagina $page")
    assertEquals(expected.toArgb(), resolved.toArgb())
    assertTrue("Velo chiaro: $resolved", resolved.luminance() > 0.85f)
    assertTrue("Il bordo $top scurisce la pagina $page", top.luminance() >= page.luminance() - 0.02f)
    assertEquals(Color(0xFFDFDFDF).toArgb(), page.toArgb())
  }

  @Composable
  private fun transparentTheme(
    mode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable (ground: Color) -> Unit,
  ) {
    FluidTheme(settings = EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
      val scheme = MaterialTheme.colorScheme
      MaterialTheme(colorScheme = scheme.copy(background = Color.Transparent)) {
        content(scheme.background)
      }
    }
  }

  private fun capture(): Bitmap {
    compose.waitForIdle()
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    repeat(2) {
      var result = -1
      compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    }
    return image
  }

  private companion object {
    const val FrameTag = "FluidGlassFrame"
  }
}
