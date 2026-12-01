package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.40 (M-06, Pampa Mail): una voce di menu col segno a inizio riga, nel menu vero dell'host dei modali. Il caso di
 * Mail: il menu dell'avatar con il pallino del colore di ogni account, e sotto «Impostazioni» senza segno.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class F8p40MenuLeadingTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val green = Color(0xFF34C759)
  private val blue = Color(0xFF007AFF)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun openAvatarMenu() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(
              Modifier
                .align(Alignment.TopCenter)
                .padding(vertical = 40.dp)
                .size(120.dp)
                .fluidContextMenu(actions = {
                  listOf(
                    FluidContextAction("Mario Rossi", leading = FluidContextLeading.Dot(green)) {},
                    FluidContextAction("Lavoro", leading = FluidContextLeading.Dot(blue)) {},
                    FluidContextAction("Impostazioni", icon = FluidIcons.Settings, startsSection = true) {},
                  )
                })
                .testTag("avatar"),
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithTag("avatar").performTouchInput { down(center) }
    compose.mainClock.advanceTimeBy(900)
    compose.waitForIdle()
    compose.onNodeWithTag("avatar").performTouchInput { up() }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
  }

  private fun label(text: String): Rect =
    compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInWindow

  private fun window(): Bitmap {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    compose.waitForIdle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun near(expected: Color, seen: Color): Boolean =
    abs(expected.red - seen.red) < 0.08f && abs(expected.green - seen.green) < 0.08f && abs(expected.blue - seen.blue) < 0.08f

  @Test
  fun `il pallino sta a inizio riga nel colore dell'account, e le etichette restano allineate`() {
    openAvatarMenu()
    val density = compose.density.density
    val mario = label("Mario Rossi")
    val work = label("Lavoro")
    val settings = label("Impostazioni")
    // La colonna del segno vale per tutte: anche «Impostazioni», senza segno, parte dove partono gli account.
    assertEquals(mario.left, work.left, 1f)
    assertEquals(mario.left, settings.left, 1f)

    // Il pallino: 12 dp al centro della colonna da 22, che finisce 12 dp prima dell'etichetta.
    val shot = window()
    val dotX = mario.left - (12f + 11f) * density
    fun at(x: Float, y: Float) = Color(shot.getPixel(x.toInt(), y.toInt()))
    val seenMario = at(dotX, mario.center.y)
    val seenWork = at(dotX, work.center.y)
    assertTrue("al posto del pallino di Mario c'e' $seenMario", near(green, seenMario))
    assertTrue("al posto del pallino di Lavoro c'e' $seenWork", near(blue, seenWork))
    // Accanto a «Impostazioni» la colonna e' vuota: niente pallino.
    val seenSettings = at(dotX, settings.center.y)
    assertTrue("accanto a Impostazioni c'e' un segno: $seenSettings", !near(green, seenSettings) && !near(blue, seenSettings))
    // Fra il pallino e l'etichetta, il vetro: il pallino e' tondo da 12 dp, non riempie la colonna.
    val gap = at(mario.left - 4f * density, mario.center.y)
    assertTrue("il pallino arriva all'etichetta: $gap", !near(green, gap))
  }
}
