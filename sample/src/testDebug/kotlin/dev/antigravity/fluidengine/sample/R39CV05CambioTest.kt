@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.glassBodyProbe
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics as ResourceOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.glass.quality.android.GlassSimulation
import dev.antigravity.fluidengine.ui.glass.quality.android.GlassVariantSignals
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F7p26WeakDeviceTest guida la politica con le metriche. Qui si controlla l'uscita del renderer Liquid. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-mdpi", application = CV05Phone::class, shadows = [GlassBenchHeap::class])
class R39CV05CambioTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun laLenteCambiaAllaPosaConLaRampa() = change(false)
  @Test fun movimentoRidottoCambiaSoloAllaPosaSenzaRampa() = change(true)

  private fun change(reduced: Boolean) {
    val old = glassBodyProbe
    val target = RenderNode("CV05")
    val warm = FluidGlassDiagnostics.warmUpEnabled
    var lens = Float.NaN
    try {
      FluidGlassDiagnostics.resetForTesting()
      FluidGlassDiagnostics.forceShaderVerdictsForTesting(true)
      FluidGlassDiagnostics.warmUpEnabled = false
      glassBodyProbe = { scope, inputs -> lens = abs(inputs.refraction) / scope.density }
      compose.mainClock.autoAdvance = false
      compose.setContent {
        FluidTheme(remember { EngineSettings() }) {
          CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f)) {
            val page = rememberGlassBackdrop()
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.White))
              Box(Modifier.size(300.dp, 140.dp).glassSurface(page, GlassDefaults.floatingTint(),
                shape = RoundedCornerShape(24.dp), role = GlassRole.Floating))
            }
          }
        }
      }
      fun frame(): Float {
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        compose.runOnUiThread {
          val decor = compose.activity.window.decorView
          target.setPosition(0, 0, decor.width, decor.height)
          val canvas = target.beginRecording()
          try { decor.draw(canvas) } finally { target.endRecording() }
        }
        return lens
      }
      repeat(16) { frame() }
      val state = FluidGlassResources.get(compose.activity).renderState(compose.activity.window)
      assertEquals(0f, lens, 0f)
      state.optics = ResourceOptics.Reduced
      val up = List(52) { frame() }
      val full = up.last()
      assertTrue("non risale $up", full > 0f)
      state.scrolling = true
      state.optics = ResourceOptics.Protected
      repeat(5) { assertEquals("non cambia a metà gesto", full, frame(), 0.0001f) }
      state.scrolling = false
      val down = List(52) { frame() }
      assertEquals(0f, down.last(), 0f)
      assertTrue("salita $up", up.zipWithNext().all { (a, b) -> a <= b })
      assertTrue("discesa $down", down.zipWithNext().all { (a, b) -> a >= b })
      for (ramp in listOf(listOf(0f) + up, listOf(full) + down)) {
        if (reduced) assertTrue("niente animazione $ramp", ramp.all { it == 0f || it == full })
        else assertTrue("scalino $ramp", ramp.zipWithNext().all { (a, b) -> abs(b - a) <= 0.121f * full })
      }
    } finally {
      target.discardDisplayList()
      glassBodyProbe = old
      FluidGlassDiagnostics.resetForTesting()
      FluidGlassDiagnostics.warmUpEnabled = warm
    }
  }

  /** Anche col calore che impone Protetto le altre tre fasce tengono lente, dimensioni e pixel di R39-E. */
  @Test fun leAltreTreFasceAncheAProtetto() {
    val diag = FluidGlassDiagnostics
    val enabled = diag.enabled
    val warm = diag.warmUpEnabled
    val old = glassBodyProbe
    val original = GlassVariantSignals.simulation
    val process = FluidGlassResources.get(compose.activity)
    val window = compose.activity.window
    var device by mutableStateOf("")
    var lens = 0f
    var scale = 0f
    try {
      diag.resetForTesting()
      diag.enabled = true
      diag.warmUpEnabled = false
      diag.forceShaderVerdictsForTesting(true)
      glassBodyProbe = { scope, input ->
        scale = scope.density
        lens = abs(input.refraction)
        assertFalse((scope as GlassRenderQuality).glassmorphism)
      }
      compose.setContent {
        if (device.isNotEmpty()) key(device) {
          FluidTheme(remember { EngineSettings() }) {
            val page = rememberGlassBackdrop()
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.White)) {
                Box(Modifier.size(176.dp, 320.dp).background(Color.Blue))
              }
              Box(Modifier.size(352.dp, 182.dp).glassSurface(page, GlassDefaults.floatingTint(),
                shape = RoundedCornerShape(24.dp), role = GlassRole.Floating))
            }
          }
        }
      }
      for (profile in listOf("s25", "s22", "ignoto")) {
        compose.runOnIdle {
          GlassVariantSignals.simulation = checkNotNull(GlassSimulation.parse("$profile,thermal=severe"))
          process.refresh()
          device = profile
        }
        compose.waitForIdle()
        assertEquals(ResourceOptics.Protected, process.decision(window).optics)
        repeat(5) {
          compose.mainClock.advanceTimeBy(64)
          R39GlassLegibilityBench.capture(window).recycle()
        }
        val shot = R39GlassLegibilityBench.capture(window)
        val pixels = IntArray(352 * 182)
        shot.getPixels(pixels, 0, 352, 0, 0, 352, 182)
        shot.recycle()
        val signature = listOf(pixels.contentHashCode(), scale.toRawBits(), lens.toRawBits(),
          diag.liveSurfaces.values.sum(), diag.liveLayers.values.sum())
        println("CV05 $profile $signature")
        // Firma di 2eb524ca. Tutti i pixel, scala e rifrazione al bit, superfici e layer vivi.
        assertEquals(listOf(-1537839274, 1060823368, 1104297329, 1, 3), signature)
        assertTrue(lens > 0f)
        assertTrue(scale > 0.25f)
      }
    } finally {
      GlassVariantSignals.simulation = original
      glassBodyProbe = old
      diag.resetForTesting()
      diag.enabled = enabled
      diag.warmUpEnabled = warm
    }
  }
}
