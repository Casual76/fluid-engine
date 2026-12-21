@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b2

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.CV05GroupShaders
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.PortraitS9
import dev.antigravity.fluidengine.sample.R39GlassLegibilityBench
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidPopoverRadius
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassStateDump
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.NativeGlassFinish
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/**
 * R40-B2 · L6 · Gli angoli del pop-up (Modal centrato) sul Tab S9 (1600 × 2560, 340 dpi) devono rendere a risoluzione
 * nativa `1f` senza scalini da ~2 px: prima la finestra catturava l'intero schermo superando il budget `GLASS` e
 * scendendo a `0.5f` (scalando 2× i bordi scolpiti dallo shader).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = PortraitS9,
  application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class],
)
class R40B2CenteredModalCornersTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val warm = FluidGlassDiagnostics.warmUpEnabled
  private var shaders: CV05GroupShaders? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassDiagnostics.warmUpEnabled = false
    GlassStateDump.activateForTesting(true)
    shaders = CV05GroupShaders()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
    compose.mainClock.autoAdvance = false
    compose.runOnUiThread {
      compose.activity.enableEdgeToEdge()
      compose.activity.window.setLayout(1600, 2560)
    }
  }

  @After fun stop() {
    shaders?.close()
    GlassStateDump.activateForTesting(false)
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = warm
  }

  private fun frame(): Bitmap {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    return R39GlassLegibilityBench.capture(compose.activity.window)
  }

  private fun nativeGlassNodes(): List<Any> =
    ReflectionHelpers.getStaticField<Set<GlassStateDump.Probe>>(GlassStateDump::class.java, "probes")
      .filterIsInstance<GlassStateDump.Actionable>()
      .filter {
        ReflectionHelpers.getField<Boolean>(it, "sampled") &&
          ReflectionHelpers.getField<Any?>(it, "onDrawLight") === NativeGlassFinish
      }

  @Test fun popUpCentratoSuTabS9RendeAngoliAScalaNativaSenzaGradini() {
    var open by mutableStateOf(false)
    var paneRect by mutableStateOf(Rect.Zero)

    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val page = rememberGlassBackdrop()
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFF282828)))
            FluidGlassModalPortal(
              visible = open,
              onDismissRequest = { open = false },
              presentation = FluidGlassModalPresentation.Popover,
              paneTitle = "Pop-up centrato",
            ) {
              Box(
                Modifier
                  .fillMaxWidth()
                  .height(220.dp)
                  .onGloballyPositioned { paneRect = it.boundsInWindow() }
                  .padding(16.dp),
              ) {
                FluidGlassIconButton(onClick = {}, size = 48.dp, backdrop = page) {}
              }
            }
            FluidGlassModalHost(host, backdrop = page)
          }
        }
      }
    }
    repeat(10) { frame().recycle() }
    open = true
    repeat(36) { frame().recycle() }
    val shot = frame()
    try {
      assertFalse("Il pop-up centrato deve essere posato", paneRect.isEmpty)
      val nodes = nativeGlassNodes()
      assertTrue("Serve almeno il nodo del pop-up centrato", nodes.isNotEmpty())
      // Il nodo della finestra del pop-up copre il palco intero (1600 x 2560).
      val modalNode = nodes.maxByOrNull {
        val packed = ReflectionHelpers.getField<Long>(it, "lastDrawSize")
        val w = java.lang.Float.intBitsToFloat((packed shr 32).toInt())
        val h = java.lang.Float.intBitsToFloat((packed and 0xFFFFFFFFL).toInt())
        w * h
      }!!
      val recordedScale = ReflectionHelpers.getField<Float>(modalNode, "recordedScale")
      val recordedRegion = ReflectionHelpers.getField<IntRect?>(modalNode, "recordedRegion")
      val recordedPacked = ReflectionHelpers.getField<Long>(modalNode, "recordedSize")
      val recordedW = (recordedPacked shr 32).toInt()
      val recordedH = (recordedPacked and 0xFFFFFFFFL).toInt()
      println(
        "L6 Tab S9 | modalScale=$recordedScale region=$recordedRegion recordedSize=${recordedW}x${recordedH} pane=$paneRect",
      )
      assertEquals(
        "Il corpo del pop-up centrato sul Tab S9 deve rendere a scala nativa 1f (non 0.5x a gradini)",
        1f,
        recordedScale,
        0f,
      )
      assertNotNull(
        "La cattura del pop-up centrato deve essere ritagliata alla finestra del pannello",
        recordedRegion,
      )
      val r = recordedRegion!!
      assertTrue("La cattura ($r) deve essere non vuota", r.width > 0 && r.height > 0)
      assertTrue(
        "La cattura ($r) deve coprire meno dell'intero schermo 1600x2560",
        r.width.toLong() * r.height < 1600L * 2560L,
      )

      // Verifica pixel sugli angoli del pop-up centrato: nell'arco diagonale dell'angolo in alto a sinistra,
      // una resa a 0.5x upscalata 2x duplica coppie di righe adiacenti generando gradini da ~2 px.
      val radiusPx = (FluidPopoverRadius.value * compose.activity.resources.displayMetrics.density).roundToInt()
      val cornerLeft = (paneRect.left - 4f).roundToInt().coerceIn(0, shot.width - 1)
      val cornerRight = (paneRect.left + radiusPx).roundToInt().coerceIn(cornerLeft + 8, shot.width)
      val yStart = (paneRect.top + radiusPx * 0.15f).roundToInt().coerceIn(0, shot.height - 2)
      val yEnd = (paneRect.top + radiusPx * 0.70f).roundToInt().coerceIn(yStart + 6, shot.height - 1)
      val outsideLuma = R39GlassLegibilityBench.luma(shot.getPixel(cornerLeft, yStart))
      val insideLuma = R39GlassLegibilityBench.luma(
        shot.getPixel((paneRect.left + radiusPx + 12f).roundToInt().coerceIn(0, shot.width - 1),
          (paneRect.top + radiusPx + 12f).roundToInt().coerceIn(0, shot.height - 1)),
      )
      val threshold = (outsideLuma + insideLuma) * 0.5f
      val width = cornerRight - cornerLeft
      val rowPixels = IntArray(width)
      val edgeX = mutableListOf<Float>()
      for (y in yStart..yEnd) {
        shot.getPixels(rowPixels, 0, width, cornerLeft, y, width, 1)
        var crossing = Float.NaN
        for (i in 1 until width) {
          val a = R39GlassLegibilityBench.luma(rowPixels[i - 1])
          val b = R39GlassLegibilityBench.luma(rowPixels[i])
          if ((a - threshold) * (b - threshold) <= 0f && a != b) {
            crossing = i - 1 + (threshold - a) / (b - a)
            break
          }
        }
        if (!crossing.isNaN()) edgeX += crossing
      }
      assertTrue("Arco d'angolo campionabile (${edgeX.size} righe)", edgeX.size >= 8)
      // Con 0.5x upscalato 2x le righe pari/dispari si ripetono a coppie (scarto medio vicino a 0 su una coppia sì e una no);
      // a 1f l'arco scende in modo continuo riga per riga senza gradini da 2 px.
      val deltas = edgeX.zipWithNext { a, b -> abs(a - b) }
      val nearZeroSteps = deltas.count { it < 0.08f }
      val maxJump = deltas.maxOrNull() ?: 0f
      println(
        "L6 arco angolo | rows=${edgeX.size} nearZero=$nearZeroSteps/${deltas.size} maxJump=${"%.2f".format(maxJump)} " +
          "edgeX=${edgeX.take(12).map { "%.2f".format(it) }}",
      )
      assertTrue(
        "L'arco dell'angolo non deve avere gradini ripetuti a coppie (nearZero=$nearZeroSteps/${deltas.size})",
        nearZeroSteps * 3 < deltas.size,
      )
    } finally {
      shot.recycle()
    }
  }
}
