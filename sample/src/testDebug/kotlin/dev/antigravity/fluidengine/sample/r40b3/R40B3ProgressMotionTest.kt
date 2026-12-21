package dev.antigravity.fluidengine.sample.r40b3

import android.graphics.Rect
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivity
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHost
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityLabels
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-B3 · n. 4 · `FluidProgressBar` e `FluidActivityMeter` (`FluidActivityHost` / `FluidActivity`):
 * - avanzamento crescente `0.2f -> 0.7f`: molla fluida come `FluidGauge` (`worst / total < 0.75`, più frame intermedi);
 * - ritorno indietro `0.7f -> 0.1f`: aggiornamento immediato in 1 fotogramma;
 * - nuovo lavoro (cambio attività) e movimento ridotto (`durationScale == 0f`): aggiornamento immediato;
 * - a riposo: 0 fotogrammi richiesti.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h800dp-port-xhdpi")
class R40B3ProgressMotionTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  @Test fun progressBarChasesForwardSnapsBackwardAndIdlesAtZeroFrames() {
    var p by mutableFloatStateOf(0.2f)
    var draws = 0
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
          FluidProgressBar(
            progress = { p },
            height = 10.dp,
            modifier = Modifier.fillMaxWidth().drawWithContent { draws++; drawContent() },
          )
        }
      }
    }
    compose.stepFrames(20)
    compose.assertIdleZeroFrames("FluidProgressBar initial idle", view, { draws })

    val forward = compose.profile(view, frames = 55) { p = 0.7f }
    assertSmoothMotion("FluidProgressBar 0.2->0.7", forward, minActiveFrames = 8)
    compose.stepFrames(25)
    compose.assertIdleZeroFrames("FluidProgressBar after forward idle", view, { draws })

    val backward = compose.profile(view, frames = 20) { p = 0.1f }
    assertInstantMotion("FluidProgressBar 0.7->0.1 backward snap", backward)
    compose.stepFrames(10)
    compose.assertIdleZeroFrames("FluidProgressBar after backward idle", view, { draws })
  }

  @Test fun progressBarRespectsReducedMotion() {
    var p by mutableFloatStateOf(0.2f)
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            FluidProgressBar(progress = { p }, height = 10.dp, modifier = Modifier.fillMaxWidth())
          }
        }
      }
    }
    compose.stepFrames(15)
    val forward = compose.profile(view, frames = 20) { p = 0.7f }
    assertInstantMotion("FluidProgressBar reduced motion 0.2->0.7", forward)
  }

  @Test fun activityMeterChasesForwardSnapsBackwardAndIdlesAtZeroFrames() {
    var p by mutableFloatStateOf(0.2f)
    val host = FluidActivityHostState()
    host.publish(FluidActivity.transfer("job-1", progress = { p }, title = "Scarico", labels = FluidActivityLabels()))
    var draws = 0
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        FluidActivityHost(host) {
          FluidScreen(
            title = "Archivio",
            modifier = Modifier.fillMaxSize().drawWithContent { draws++; drawContent() },
            toolbar = { title(FluidToolbarTitleMode.Inline) },
          ) {}
        }
      }
    }
    compose.stepFrames(10)
    val topBar = Rect(0, 0, view.width, (120 * view.resources.displayMetrics.density).toInt().coerceAtMost(view.height))
    // Primo disegno hardware così GlassProbe/backdrop del vetro si assestano prima della misura a riposo.
    compose.captureWindow(view, topBar).recycle()
    compose.stepFrames(90)
    compose.assertIdleZeroFrames("FluidActivityMeter initial idle", view, { draws }, region = topBar)

    val forward = compose.profile(view, frames = 55, region = topBar) { p = 0.7f }
    assertSmoothMotion("FluidActivityMeter 0.2->0.7", forward, minActiveFrames = 8)
    compose.stepFrames(30)
    compose.assertIdleZeroFrames("FluidActivityMeter after forward idle", view, { draws }, region = topBar)

    val backward = compose.profile(view, frames = 20, region = topBar) { p = 0.1f }
    assertInstantMotion("FluidActivityMeter 0.7->0.1 backward snap", backward)
    compose.stepFrames(15)
    compose.assertIdleZeroFrames("FluidActivityMeter after backward idle", view, { draws }, region = topBar)
  }

  @Test fun activityMeterSnapsImmediatelyOnNewJob() {
    var p1 by mutableFloatStateOf(0.2f)
    var p2 by mutableFloatStateOf(0.8f)
    val host = FluidActivityHostState()
    host.publish(FluidActivity.transfer("job-1", progress = { p1 }, title = "Lavoro", labels = FluidActivityLabels()))
    var draws = 0
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        FluidActivityHost(host) {
          FluidScreen(
            title = "Archivio",
            modifier = Modifier.fillMaxSize().drawWithContent { draws++; drawContent() },
            toolbar = { title(FluidToolbarTitleMode.Inline) },
          ) {}
        }
      }
    }
    compose.stepFrames(10)
    val topBar = Rect(0, 0, view.width, (120 * view.resources.displayMetrics.density).toInt().coerceAtMost(view.height))
    // Primo disegno hardware così GlassProbe/backdrop del vetro si assestano prima dello scambio lavoro.
    compose.captureWindow(view, topBar).recycle()
    compose.stepFrames(90)
    compose.assertIdleZeroFrames("FluidActivityMeter before job swap", view, { draws }, region = topBar)

    // Cambio lavoro (nuovo id): lo scambio R7 + respiro del vetro (`FluidMotion.PlaneContentBreath`)
    // anima solo il vetro/contenuto, mentre `FluidActivityMeter` nasce già a 0.8f senza inseguire da 0.2f.
    val swap = compose.profile(view, frames = 90, region = topBar) {
      host.publish(FluidActivity.transfer("job-2", progress = { p2 }, title = "Lavoro", labels = FluidActivityLabels()))
      host.remove("job-1")
    }
    val tail = swap.deltas.takeLast(10)
    org.junit.Assert.assertEquals(
      "nuovo lavoro assestato senza coda di molla residua (active=${swap.activeFrames}, nonZeroLast=${swap.deltas.indexOfLast { it > 0L }}, tail=$tail)",
      List(10) { 0L },
      tail,
    )
    compose.assertIdleZeroFrames("FluidActivityMeter after job swap", view, { draws }, region = topBar)

    // Sul nuovo lavoro un incremento successivo insegue comunque con la molla fluida.
    val nextForward = compose.profile(view, frames = 55, region = topBar) { p2 = 0.98f }
    assertSmoothMotion("FluidActivityMeter job-2 0.8->0.98", nextForward, minActiveFrames = 4)
    compose.stepFrames(30)
    compose.assertIdleZeroFrames("FluidActivityMeter job-2 after forward idle", view, { draws }, region = topBar)
  }

  @Test fun activityMeterRespectsReducedMotion() {
    var p by mutableFloatStateOf(0.2f)
    val host = FluidActivityHostState()
    host.publish(FluidActivity.transfer("job-1", progress = { p }, title = "Scarico", labels = FluidActivityLabels()))
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidActivityHost(host) {
            FluidScreen(
              title = "Archivio",
              modifier = Modifier.fillMaxSize(),
              toolbar = { title(FluidToolbarTitleMode.Inline) },
            ) {}
          }
        }
      }
    }
    compose.stepFrames(40)
    val topBar = Rect(0, 0, view.width, (120 * view.resources.displayMetrics.density).toInt().coerceAtMost(view.height))
    val forward = compose.profile(view, frames = 20, region = topBar) { p = 0.7f }
    assertInstantMotion("FluidActivityMeter reduced motion 0.2->0.7", forward)
  }
}
