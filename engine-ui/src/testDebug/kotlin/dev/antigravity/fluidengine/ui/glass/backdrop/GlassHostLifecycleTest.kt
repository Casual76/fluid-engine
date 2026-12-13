package dev.antigravity.fluidengine.ui.glass.backdrop

import android.os.Looper
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.ReusableContentHost
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.fluidGlassId
import dev.antigravity.fluidengine.ui.fluid.fluidGlassPanel
import dev.antigravity.fluidengine.ui.fluid.fluidGlassUnion
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.emptyBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowView

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class GlassHostLifecycleTest {
  @Test fun windowTraversalAfterDeactivationAndReactivation() {
    // Il contenitore e un fondale con modificatore costante condividono il ciclo di vita.
    var paintings = 0
    val fixed = Modifier.offset(28.dp, 280.dp).size(100.dp).drawBackdrop(
      backdrop = emptyBackdrop(),
      shape = { RectangleShape },
      effects = {},
      highlight = null,
      shadow = null,
      onDrawFront = { paintings++ },
    )
    val diagnostics = FluidGlassDiagnostics
    val wasEnabled = diagnostics.enabled
    fun live() = diagnostics.liveNodes.getValue(FluidGlassNodeKind.Backdrop)
    val before = live()
    var active by mutableStateOf(true)
    var draws = 0
    // La composizione ha un Recomposer suo, con i fotogrammi dati dalla prova. Quello della finestra corre su
    // AndroidUiDispatcher.Main, statico nel processo: se una prova Compose precedente finisce con un suo invio in coda,
    // Robolectric svuota il looper e il dispatcher resta segnato come «già inviato» per tutto il resto della JVM.
    // Gli effetti della scena (il contenitore che calcola i suoi pezzi) non partirebbero mai.
    val clock = BroadcastFrameClock()
    var frameNanos = 1_000_000_000L
    val scope = CoroutineScope(Dispatchers.Main.immediate + clock)
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    fun advance(frames: Int) = repeat(frames) {
      Snapshot.sendApplyNotifications()
      shadowOf(Looper.getMainLooper()).idle()
      frameNanos += 16_000_000L
      clock.sendFrame(frameNanos)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }

    ShadowView.setUseRealDrawTraversals(true)
    try {
      diagnostics.enabled = true
      ShadowChoreographer.setPaused(true)
      ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
      Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
        val activity = controller.get()
        val tree = activity.window.decorView.viewTreeObserver
        val counter = ViewTreeObserver.OnDrawListener { draws++ }
        tree.addOnDrawListener(counter)
        try {
          val initial = diagnostics.totalCaptures
          val root = ComposeView(activity)
          root.setParentCompositionContext(recomposer)
          root.setContent {
            FluidTheme(settings = EngineSettings()) {
              Box(Modifier.fillMaxSize()) {
                val glass = rememberGlassBackdrop()
                Box(Modifier.fillMaxSize().glassBackdropSource(glass).background(Color.Blue))
                ReusableContentHost(active) {
                  val ids = rememberFluidGlassNamespace()
                  val tint = GlassDefaults.floatingTint()
                  FluidGlassContainer(Modifier.offset(28.dp, 80.dp).size(280.dp, 140.dp)) {
                    repeat(2) { i ->
                      Box(Modifier.offset((16 + 112 * i).dp, 20.dp).size(100.dp)
                        .fluidGlassId(i, ids).fluidGlassUnion("pair", ids)
                        .fluidGlassPanel(glass, tint, FluidCapsuleShape, large = false))
                    }
                  }
                  Box(fixed)
                }
              }
            }
          }
          activity.setContentView(root)
          advance(100)
          assertEquals(before + 2, live())
          val mounted = draws
          assertTrue(mounted > 0)
          assertTrue(diagnostics.totalCaptures > initial)
          val painted = paintings
          assertTrue(painted > 0)
          // Il Box conserva i figli. È la finestra stessa a richiedere il disegno successivo.
          active = false
          advance(16)
          assertTrue(draws > mounted)
          assertEquals(before, live())
          assertEquals(painted, paintings)
          val captures = diagnostics.totalCaptures
          active = true
          advance(40)
          assertEquals(before + 2, live())
          assertTrue(diagnostics.totalCaptures > captures)
          assertTrue(paintings > painted)
        } finally {
          if (tree.isAlive) tree.removeOnDrawListener(counter)
        }
      }
      assertEquals(before, live())
    } finally {
      recomposer.cancel()
      scope.cancel()
      diagnostics.enabled = wasEnabled
      ShadowView.setUseRealDrawTraversals(false)
    }
  }
}
