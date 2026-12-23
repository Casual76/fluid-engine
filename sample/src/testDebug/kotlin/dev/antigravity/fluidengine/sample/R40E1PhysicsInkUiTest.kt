package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsInk
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsInkContent
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurface
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsInk
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40 · E1 · La faccia pubblica: `fluidPhysicsSurface(glass, ink)` con [FluidPhysicsInkContent], come la scrive un'app.
 * Il lettore della sonda è controllato e il vetro non si disegna: si provano sonda, giro, albero e ripieghi, non la GPU.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31, 35], qualifiers = "w400dp-h900dp-xhdpi")
class R40E1PhysicsInkUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val fund = mutableStateOf(Color.White)
  private val glass = mutableStateOf(FluidGlass.clear(dimming = 0f, magnification = 0.22f))
  private var ink: FluidPhysicsInk? = null

  /**
   * Chi disegna la finestra (per svegliare la sonda) tiene il vetro a zero: il corpo dei gruppi, sotto Robolectric, non
   * compila («program is too large»). Sonda, giro e inchiostro non dipendono dall'intensità.
   */
  private var amount = 1f
  private val colours = ArrayList<Color>()
  private var diagnosticsWere = false
  private var warmUpWas = true

  @Before fun start() {
    diagnosticsWere = FluidGlassDiagnostics.enabled
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.warmUpEnabled = false
    if (liquid) FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassProbeDiagnostics.readerForTesting = { fund.value }
  }

  @After fun stop() {
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

  private val liquid get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

  private fun frames(count: Int) = repeat(count) {
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun drawWindow() = compose.runOnUiThread {
    val view = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    try { view.draw(Canvas(bitmap)) } finally { bitmap.recycle() }
  }

  @Composable private fun Scene(withInk: Boolean, surface: @Composable (Modifier, FluidPhysicsInk?) -> Modifier) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val own = if (withInk) rememberFluidPhysicsInk() else null
      ink = own
      Box(surface(Modifier.size(120.dp), own)) {
        val label: @Composable () -> Unit = {
          val colour = LocalContentColor.current
          if (colours.lastOrNull() != colour) colours += colour
          Text("All'ombra", color = colour)
        }
        if (own != null) FluidPhysicsInkContent(own) { label() } else label()
      }
    }
  }

  private fun show(withInk: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val backdrop = rememberGlassBackdrop()
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).drawBehind { drawRect(fund.value) })
        // Con gli shader veri Robolectric non disegna: albero, sonda e inchiostro sono veri.
        Box(if (liquid) Modifier.drawWithContent { } else Modifier) {
          Scene(withInk) { modifier, own ->
            val state = rememberFluidPhysicsState(FluidForm.circle(Offset(120f, 120f), 120f))
            modifier.fluidPhysicsSurface(
              state, backdrop, GlassDefaults.controlTint(), intensity = { amount }, glass = glass.value, ink = own,
            )
          }
        }
      }
    }
    frames(120)
  }

  @Test fun `le scritte di una superficie che viaggia passano da scure a chiare una volta sola`() {
    assumeTrue(liquid)
    amount = 0f
    show(withInk = true)
    assertEquals(1, FluidGlassProbeDiagnostics.liveProbes)
    assertFalse(checkNotNull(ink).isOnDark)
    assertTrue("scure sul bianco: $colours", colours.last().luminance() < 0.2f)
    val before = colours.size
    fund.value = Color.Black
    Snapshot.sendApplyNotifications()
    drawWindow()
    frames(180)
    assertTrue(checkNotNull(ink).isOnDark)
    assertTrue("chiare sul nero: $colours", colours.last().luminance() > 0.8f)
    assertEquals("un cambio solo: $colours", before + 1, colours.size)
  }

  @Test fun `senza inchiostro non c'e sonda, e i nodi sono quelli del vetro di serie`() {
    assumeTrue(liquid)
    glass.value = FluidGlass.Regular
    show(withInk = false)
    assertEquals(0, FluidGlassProbeDiagnostics.liveProbes)
    val nodes = FluidGlassDiagnostics.liveNodes.toMap()
    val layers = FluidGlassDiagnostics.liveLayers.toMap()
    // La goccia costa come il vetro di serie: cambiano solo i numeri dello shader.
    glass.value = FluidGlass.clear(dimming = 0f, magnification = 0.22f)
    frames(10)
    assertEquals(nodes, FluidGlassDiagnostics.liveNodes.toMap())
    assertEquals(layers, FluidGlassDiagnostics.liveLayers.toMap())
    assertEquals(0, FluidGlassProbeDiagnostics.liveProbes)
  }

  @Test fun `su Android 12 la goccia e il vetro di prima, e le scritte restano del tema`() {
    assumeTrue(!liquid)
    show(withInk = true)
    assertEquals(0, FluidGlassDiagnostics.liveSurfaces.getValue(FluidGlassModel.Liquid))
    assertEquals(1, FluidGlassDiagnostics.liveSurfaces.getValue(FluidGlassModel.Classic))
    assertEquals(0, FluidGlassProbeDiagnostics.liveProbes)
    val before = colours.size
    fund.value = Color.Black
    Snapshot.sendApplyNotifications()
    drawWindow()
    frames(60)
    assertEquals("nessun giro: $colours", before, colours.size)
    assertFalse(checkNotNull(ink).isOnDark)
  }
}
