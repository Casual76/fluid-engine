package dev.antigravity.fluidengine.aiui.aria

import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
 * R40 · K-18 (`engine-ai-ui`) · Se `animated` (`canMove`) diventa falso o la scala animazioni passa a `0` a metà di un
 * tuffo `poke`, `cueSince` non deve congelarsi per riprendere il tuffo al ritorno del movimento: va consumato subito
 * (`cueSince = CueSeconds`) senza cambiare di un pixel la posa ferma.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class R40K18AriaPokeCancelTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val pearls = ArrayList<AriaPearl>()
  private val probe: (AriaPearl) -> Unit = { pearl -> if (pearl !in pearls) pearls.add(pearl) }
  private var scene by mutableStateOf<(@Composable () -> Unit)?>(null)
  private var started = false
  private val window = RenderNode("perla-k18 • finestra")

  @Before fun setUp() {
    compose.mainClock.autoAdvance = false
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
  }

  @After fun tearDown() {
    FluidGlassDiagnostics.forceAmbientForTesting(null)
    FluidGlassDiagnostics.resetForTesting()
    window.discardDisplayList()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
    Snapshot.sendApplyNotifications()
  }

  private fun draw() = compose.runOnUiThread {
    val view = compose.activity.window.decorView
    window.setPosition(0, 0, view.width, view.height)
    val canvas = window.beginRecording()
    try {
      view.draw(canvas)
    } finally {
      window.endRecording()
    }
  }

  private fun show(content: @Composable () -> Unit) {
    pearls.clear()
    scene = content
    if (!started) {
      started = true
      compose.setContent {
        val current = scene ?: return@setContent
        key(current) {
          FluidTheme(settings = EngineSettings(themeMode = ThemeMode.DARK)) {
            CompositionLocalProvider(LocalAriaStage provides remember { AriaStage() }, LocalAriaPearlProbe provides probe) {
              Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { current() }
            }
          }
        }
      }
    }
    advance(160)
    draw()
    advance(64)
  }

  private fun dives(pearl: AriaPearl, ms: Long): Int {
    var count = 0
    var was = pearl.sim.cueing
    var left = ms
    while (left > 0) {
      advance(16)
      val now = pearl.sim.cueing
      if (now && !was) count++
      was = now
      left -= 16
    }
    return count
  }

  @Test fun `animated falso a meta tuffo consuma il tuffo, non cambia la posa ferma, e un nuovo poke dopo funziona`() {
    val baseline = AriaPearlSim(FluidAriaState.Idle, AriaPearlSize.Small).apply {
      still = true
      snap()
    }.p.copyOf()

    var animated by mutableStateOf(true)
    var poke by mutableIntStateOf(0)
    show {
      FluidAriaMark(
        FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small,
        animated = animated, poke = poke,
      )
    }
    val pearl = pearls.single()
    advance(400)
    assertFalse(pearl.sim.cueing)

    // Parte il tuffo e arriva a metà (~160 ms su 500 ms).
    poke = 1
    advance(160)
    assertTrue("il tuffo deve essere in corso a metà", pearl.sim.cueing)

    // Si spegne animated a metà tuffo: il tuffo va consumato e la posa ferma resta identica.
    animated = false
    advance(160)
    assertFalse("con animated=false il tuffo in corso deve essere consumato", pearl.sim.cueing)
    assertArrayEquals("la posa ferma non cambia di un pixel", baseline, pearl.sim.p, 0f)

    // Al ritorno di animated il vecchio tuffo non deve riprendere.
    animated = true
    advance(64)
    assertFalse("al ritorno di animated il vecchio tuffo non riprende", pearl.sim.cueing)
    assertEquals("nessun tuffo ripreso dopo il ritorno", 0, dives(pearl, 800))

    // Un nuovo poke dopo il ritorno funziona normalmente.
    poke = 2
    assertEquals("un nuovo poke dopo il ritorno fa il suo tuffo", 1, dives(pearl, 900))
    assertFalse(pearl.sim.cueing)
  }

  @Test fun `scala animazioni a zero a meta tuffo consuma il tuffo, non cambia la posa ferma, e un nuovo poke dopo funziona`() {
    val baseline = AriaPearlSim(FluidAriaState.Idle, AriaPearlSize.Small).apply {
      still = true
      snap()
    }.p.copyOf()

    var durationScale by mutableFloatStateOf(1f)
    var poke by mutableIntStateOf(0)
    show {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = durationScale)) {
        FluidAriaMark(
          FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small,
          poke = poke,
        )
      }
    }
    val pearl = pearls.single()
    advance(400)

    poke = 1
    advance(160)
    assertTrue("il tuffo deve essere in corso a metà", pearl.sim.cueing)

    // Scala animazioni a 0 a metà tuffo.
    durationScale = 0f
    advance(160)
    assertFalse("con durationScale=0 il tuffo in corso deve essere consumato", pearl.sim.cueing)
    assertArrayEquals("la posa ferma non cambia di un pixel", baseline, pearl.sim.p, 0f)

    // Scala animazioni di nuovo a 1: il vecchio tuffo non riprende.
    durationScale = 1f
    advance(64)
    assertFalse("al ritorno della scala il vecchio tuffo non riprende", pearl.sim.cueing)
    assertEquals("nessun tuffo ripreso dopo il ritorno della scala", 0, dives(pearl, 800))

    // Nuovo poke funziona normalmente.
    poke = 2
    assertEquals("un nuovo poke dopo il ritorno della scala fa il suo tuffo", 1, dives(pearl, 900))
    assertFalse(pearl.sim.cueing)
  }

  @Test fun `tuffo intero non interrotto resta invariato`() {
    var poke by mutableIntStateOf(0)
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small, poke = poke) }
    val pearl = pearls.single()
    advance(400)

    poke = 1
    advance(160)
    assertTrue("tuffo attivo a 160 ms", pearl.sim.cueing)
    advance(160)
    assertTrue("tuffo ancora attivo a 320 ms", pearl.sim.cueing)
    advance(400)
    assertFalse("tuffo concluso dopo 500 ms", pearl.sim.cueing)
  }
}
