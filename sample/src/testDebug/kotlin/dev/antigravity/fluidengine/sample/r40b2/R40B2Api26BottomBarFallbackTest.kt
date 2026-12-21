@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b2

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.R39GlassLegibilityBench
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarInlineBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassFalloff
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * R40-B2 · M-194 · Android 8 (API 26–30): la barra in basso senza sfocatura (`!isRenderEffectSupported()`) non deve
 * lasciar leggere nitidamente il contenuto ad alto contrasto sottostante né attraverso la pillola selezionata (puck) né
 * attraverso i controlli di vetro di ripiego, in chiaro e in scuro; su API 35 / Liquid il comportamento resta invariato.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R40B2Api26BottomBarFallbackTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val warmUp = FluidGlassDiagnostics.warmUpEnabled

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = warmUp
  }

  private fun settle() {
    repeat(12) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun measureStripeSwing(shot: Bitmap, region: Rect): Int {
    val left = region.left.roundToInt().coerceIn(0, shot.width - 1)
    val top = region.top.roundToInt().coerceIn(0, shot.height - 1)
    val right = region.right.roundToInt().coerceIn(left + 1, shot.width)
    val bottom = region.bottom.roundToInt().coerceIn(top + 1, shot.height)
    val w = right - left
    val h = bottom - top
    val pixels = IntArray(w * h)
    shot.getPixels(pixels, 0, w, left, top, w, h)
    var minLuma = 255
    var maxLuma = 0
    for (c in pixels) {
      val r = c shr 16 and 0xFF
      val g = c shr 8 and 0xFF
      val b = c and 0xFF
      val l = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt()
      if (l < minLuma) minLuma = l
      if (l > maxLuma) maxLuma = l
    }
    return maxLuma - minLuma
  }

  private fun runApi26Check(dark: Boolean) {
    assertFalse("API 26 non supporta RenderEffect", isRenderEffectSupported())
    var barRect by mutableStateOf(Rect.Zero)
    var tab1Rect by mutableStateOf(Rect.Zero)
    var tab3Rect by mutableStateOf(Rect.Zero)
    var controlRect by mutableStateOf(Rect.Zero)
    var rawPageRect by mutableStateOf(Rect.Zero)

    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false, reducedMotion = true) }) {
        val page = rememberGlassBackdrop()
        val scroll = rememberFluidFloatingTabBarScrollConnection(inlineBehavior = FluidFloatingTabBarInlineBehavior.Never)
        Box(Modifier.fillMaxSize()) {
          // Sfondo ad altissimo contrasto (strisce bianco/nero come testo fitto) direttamente dietro la barra in basso.
          Box(
            Modifier
              .fillMaxSize()
              .glassBackdropSource(page)
              .background(Color.White)
              .drawBehind {
                val stripe = 24f
                var x = 0f
                var black = true
                while (x < size.width) {
                  drawRect(if (black) Color.Black else Color.White, Offset(x, 0f), Size(stripe, size.height))
                  x += stripe
                  black = !black
                }
              },
          )
          // Fascia nuda di riferimento in alto.
          Box(
            Modifier
              .align(Alignment.TopCenter)
              .padding(top = 80.dp)
              .size(200.dp, 40.dp)
              .onGloballyPositioned { rawPageRect = it.boundsInWindow() },
          )
          // Controllo di vetro di ripiego (come i gruppi della barra inferiore).
          Box(
            Modifier
              .align(Alignment.BottomCenter)
              .padding(bottom = 140.dp)
              .size(220.dp, 48.dp)
              .onGloballyPositioned { controlRect = it.boundsInWindow() }
              .glassSurface(
                state = page,
                tint = GlassDefaults.controlTint(),
                shape = FluidCapsuleShape,
                role = GlassRole.Interactive,
              ),
          )
          // Barra inferiore vera con pillola selezionata sulla prima scheda.
          Box(
            Modifier
              .align(Alignment.BottomCenter)
              .padding(bottom = 24.dp)
              .onGloballyPositioned { barRect = it.boundsInWindow() },
          ) {
            FluidFloatingTabBar(
              selectedTabKey = "uno",
              scrollConnection = scroll,
              backdrop = page,
            ) {
              // Segnaposto invisibili dentro la prima scheda (puck selezionato) e la terza (non selezionata)
              // per campionare esattamente l'interno della pillola centrata della barra.
              tab(
                key = "uno",
                title = {},
                icon = { Box(Modifier.size(40.dp, 28.dp).onGloballyPositioned { tab1Rect = it.boundsInWindow() }) },
                onClick = {},
              )
              tab(key = "due", title = {}, icon = {}, onClick = {})
              tab(
                key = "tre",
                title = {},
                icon = { Box(Modifier.size(40.dp, 28.dp).onGloballyPositioned { tab3Rect = it.boundsInWindow() }) },
                onClick = {},
              )
            }
          }
        }
      }
    }
    settle()
    val shot = R39GlassLegibilityBench.capture(compose.activity.window)
    try {
      assertFalse(barRect.isEmpty)
      assertFalse(tab1Rect.isEmpty)
      assertFalse(tab3Rect.isEmpty)
      assertFalse(controlRect.isEmpty)
      val rawSwing = measureStripeSwing(shot, rawPageRect)
      assertTrue("Lo sfondo nudo deve avere strisce ad alto contrasto ($rawSwing)", rawSwing >= 240)

      // Interno esatto della prima scheda (pillola selezionata / puck) e della terza scheda (non selezionata).
      val selectedPuckProbe = Rect(
        left = tab1Rect.left - 8f,
        top = tab1Rect.top,
        right = tab1Rect.right + 8f,
        bottom = tab1Rect.bottom,
      )
      val unselectedBarProbe = Rect(
        left = tab3Rect.left - 8f,
        top = tab3Rect.top,
        right = tab3Rect.right + 8f,
        bottom = tab3Rect.bottom,
      )
      val controlProbe = Rect(
        left = controlRect.left + 32f,
        top = controlRect.top + 10f,
        right = controlRect.right - 32f,
        bottom = controlRect.bottom - 10f,
      )

      val puckSwing = measureStripeSwing(shot, selectedPuckProbe)
      val barSwing = measureStripeSwing(shot, unselectedBarProbe)
      val controlSwing = measureStripeSwing(shot, controlProbe)
      val puckLuma = R39GlassLegibilityBench.meanLuma(shot, selectedPuckProbe)
      val barLuma = R39GlassLegibilityBench.meanLuma(shot, unselectedBarProbe)

      println(
        "M-194 dark=$dark | raw=$rawSwing | puckSwing=$puckSwing | barSwing=$barSwing | controlSwing=$controlSwing" +
          " | puckLuma=${"%.3f".format(puckLuma)} barLuma=${"%.3f".format(barLuma)}",
      )
      assertTrue(
        "dark=$dark: la pillola selezionata della barra in basso lascia trasparire troppo lo sfondo (swing=$puckSwing)",
        puckSwing <= 18,
      )
      assertTrue(
        "dark=$dark: la barra in basso lascia trasparire troppo lo sfondo (swing=$barSwing)",
        barSwing <= 18,
      )
      assertTrue(
        "dark=$dark: il controllo di ripiego lascia trasparire troppo lo sfondo (swing=$controlSwing)",
        controlSwing <= 18,
      )
      assertTrue(
        "dark=$dark: la pillola selezionata deve restare distinguibile dalla barra (puck=$puckLuma, bar=$barLuma)",
        abs(puckLuma - barLuma) >= 0.015f,
      )
    } finally {
      shot.recycle()
    }
  }

  @Config(sdk = [26])
  @Test fun api26ChiaroBarraInBassoAttenuaTestoSotto() = runApi26Check(dark = false)

  @Config(sdk = [26])
  @Test fun api26ScuroBarraInBassoAttenuaTestoSotto() = runApi26Check(dark = true)

  @Config(sdk = [35])
  @Test fun api35VetroLiquidInvariato() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    assertTrue(isRenderEffectSupported())
    var resolvedModel: FluidGlassModel? = null
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val page = rememberGlassBackdrop()
        val scroll = rememberFluidFloatingTabBarScrollConnection(inlineBehavior = FluidFloatingTabBarInlineBehavior.Never)
        resolvedModel = rememberFluidGlassModel(FluidCapsuleShape, GlassFalloff.Uniform, GlassDefaults.optics(GlassRole.Floating))
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.White))
          Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)) {
            FluidFloatingTabBar(selectedTabKey = "uno", scrollConnection = scroll, backdrop = page) {
              tab(key = "uno", title = { Text("Uno") }, icon = {}, onClick = {})
              tab(key = "due", title = { Text("Due") }, icon = {}, onClick = {})
            }
          }
        }
      }
    }
    settle()
    assertEquals(FluidGlassModel.Liquid, resolvedModel)
  }
}
