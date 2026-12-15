package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.accessibilityInfo
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.frames
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.screenBounds
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassSize
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-167 (Pampa Mail, F6.6 Giro 0, critico C2): `FluidButtonSize.Small` è alto 40 dp, e il critico ha letto nel codice
 * (`FluidControls.kt:130,250,412-437`) un bersaglio del tocco di 40 dp, sotto i 48 dell'accessibilità, senza
 * `minimumInteractiveComponentSize()`. Richiesta: 40 dp a vista, 48 di bersaglio, senza spostare il disegno.
 *
 * Qui si misura quello che vedono davvero TalkBack e i controlli ATF (il nodo di accessibilità che costruisce Compose, coi
 * suoi confini sullo schermo) e il dito (un tocco 3 dp sopra la capsula), e che la capsula e il suo posto restino quelli di
 * prima (40 dp, R6 C4b). In ogni stile e taglia d'ambiente Compact, e con la taglia scritta.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R39M167SmallButtonTargetTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private val clicks = HashMap<String, Int>()

  private fun show() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize().padding(40.dp)) {
          Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for (style in FluidButtonStyle.entries) {
              val tag = "small-$style"
              FluidButton("Archivia", onClick = { clicks[tag] = (clicks[tag] ?: 0) + 1 }, modifier = Modifier.testTag(tag),
                style = style, size = FluidButtonSize.Small)
            }
            CompositionLocalProvider(LocalFluidGlassSize provides FluidGlassSize.Compact) {
              FluidButton("Ambiente", onClick = { clicks["ambiente"] = (clicks["ambiente"] ?: 0) + 1 }, modifier = Modifier.testTag("ambiente"))
            }
          }
        }
      }
    }
    compose.frames(30)
  }

  private val tags = FluidButtonStyle.entries.map { "small-$it" } + "ambiente"

  @Test fun `la capsula Small resta alta 40 dp e al suo posto`() {
    show()
    val dp = compose.activity.resources.displayMetrics.density
    val seen = ArrayList<String>()
    var previousBottom = Float.NaN
    for (tag in tags) {
      val b = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
      seen += "$tag ${"%.1f".format(b.height / dp)} dp a ${"%.1f".format(b.top / dp)}"
      assertEquals("$tag: la capsula a vista", FluidButtonDefaults.height(FluidButtonSize.Small).value, b.height / dp, 0.5f)
      // Il disegno non si sposta: 16 dp fra due tasti, come con un tasto alto 40 (con un riquadro da 48 sarebbero 24).
      if (!previousBottom.isNaN()) assertEquals("$tag: lo spazio dal tasto sopra", 16f, (b.top - previousBottom) / dp, 0.5f)
      previousBottom = b.bottom
    }
    println("R39 M-167 capsule: " + seen.joinToString("; "))
  }

  @Test fun `TalkBack e ATF vedono un bersaglio di almeno 48 dp`() {
    show()
    val dp = compose.activity.resources.displayMetrics.density
    val seen = ArrayList<String>()
    for (tag in tags) {
      val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
      val touch = node.touchBoundsInRoot
      val info = compose.runOnUiThread { accessibilityInfo(compose.activity, node) }
      assertNotNull("$tag: nessun nodo di accessibilità", info)
      val screen = info!!.screenBounds()
      seen += "$tag tocco ${"%.1f".format(touch.height / dp)} dp, TalkBack ${"%.1f".format(screen.height() / dp)}×${"%.1f".format(screen.width() / dp)} dp, cliccabile=${info.isClickable}"
      assertTrue("$tag: bersaglio del tocco alto ${touch.height / dp} dp", touch.height / dp >= 47.5f)
      assertTrue("$tag: il nodo di TalkBack è alto ${screen.height() / dp} dp", screen.height() / dp >= 47.5f)
      assertTrue("$tag: il nodo di TalkBack è largo ${screen.width() / dp} dp", screen.width() / dp >= 47.5f)
    }
    println("R39 M-167 bersagli: " + seen.joinToString("; "))
  }

  @Test fun `un tocco 3 dp sopra e sotto la capsula clicca il tasto`() {
    show()
    val dp = compose.activity.resources.displayMetrics.density
    for (tag in tags) {
      compose.onNodeWithTag(tag).performTouchInput { click(Offset(width / 2f, -3f * dp)) }
      compose.frames(20)
      compose.onNodeWithTag(tag).performTouchInput { click(Offset(width / 2f, height + 3f * dp)) }
      compose.frames(20)
      assertEquals("$tag: i due tocchi fuori dalla capsula, a 3 dp", 2, clicks[tag] ?: 0)
    }
  }
}
