package dev.antigravity.fluidengine.ui.fluid

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.State
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

/**
 * R39 · FY-78 (Fluidify). `FluidSkeletonGroup { … }` è pubblico: dà **un respiro solo** ai `FluidSkeleton` liberi che
 * ha dentro, come fanno già le forme pronte; dentro un gruppo già aperto non ne crea un secondo. Qui si conta il respiro
 * che ogni posto vede (`LocalSkeletonPulse`): lo stesso `State`, mai due. Il disegno vero, dall'esterno del modulo, è in
 * `R39FY78SkeletonGroupApiTest` della galleria.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39FY78SkeletonGroupTest {

  private val motion = FluidMotionPolicy(durationScale = 1f)

  private var wasPaused = false
  private lateinit var frameDelay: Duration

  @Before fun preparaFotogrammi() {
    // Con la consegna immediata dei fotogrammi, il respiro infinito riempie la coda
    // dentro idleFor senza mai lasciargli raggiungere il termine dei 64 ms.
    wasPaused = ShadowChoreographer.isPaused()
    frameDelay = ShadowChoreographer.getFrameDelay()
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
  }

  @After fun ripristinaFotogrammi() {
    ShadowChoreographer.setFrameDelay(frameDelay)
    ShadowChoreographer.setPaused(wasPaused)
  }

  /** Compone [content] in un'attività vera e dice cosa hanno visto i posti, nell'ordine in cui li ha composti. */
  private fun compose(policy: FluidMotionPolicy = motion, content: @androidx.compose.runtime.Composable () -> Unit) {
    // Il dispatcher della finestra sopravvive al reset del looper di Robolectric. Come in
    // GlassHostLifecycleTest, diamo alla scena una composizione e un orologio solo suoi.
    val clock = BroadcastFrameClock()
    val scope = CoroutineScope(Dispatchers.Main.immediate + clock)
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    val main = shadowOf(Looper.getMainLooper())
    try {
      Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
        controller.get().setContent(parent = recomposer) {
          CompositionLocalProvider(LocalFluidMotionPolicy provides policy) { content() }
        }
        repeat(4) { frame ->
          clock.sendFrame((frame + 1) * 16_000_000L)
          main.idleFor(Duration.ofMillis(16))
        }
      }
    } finally {
      recomposer.cancel()
      scope.cancel()
      main.idle()
    }
  }

  @Test fun `fuori da un gruppo nessuno ha un respiro in prestito`() {
    var seen: State<Float>? = null
    compose { seen = LocalSkeletonPulse.current }
    assertNull(seen)
  }

  @Test fun `i posti dentro un gruppo vedono lo stesso respiro`() {
    val seen = mutableListOf<State<Float>?>()
    compose {
      FluidSkeletonGroup {
        seen += LocalSkeletonPulse.current
        seen += LocalSkeletonPulse.current
      }
    }
    assertEquals(2, seen.size)
    assertNotNull("dentro il gruppo c'è un respiro", seen[0])
    assertSame("lo stesso respiro per tutti", seen[0], seen[1])
  }

  @Test fun `un gruppo dentro un gruppo non crea un secondo respiro`() {
    var outer: State<Float>? = null
    var inner: State<Float>? = null
    compose {
      FluidSkeletonGroup {
        outer = LocalSkeletonPulse.current
        FluidSkeletonGroup { inner = LocalSkeletonPulse.current }
      }
    }
    assertNotNull(outer)
    assertSame("dentro un gruppo già aperto il respiro è quello di fuori", outer, inner)
  }

  @Test fun `una forma pronta dentro un gruppo dello scheletro libero usa il respiro del gruppo`() {
    // FluidSkeletonRow apre il suo gruppo con lo stesso meccanismo: dentro un FluidSkeletonGroup non ne apre un altro.
    var group: State<Float>? = null
    var inRow: State<Float>? = null
    compose {
      FluidSkeletonGroup {
        group = LocalSkeletonPulse.current
        FluidSkeletonRow()
        inRow = LocalSkeletonPulse.current
      }
    }
    assertSame(group, inRow)
  }

  @Test fun `due gruppi fratelli hanno due respiri, che battono comunque insieme perché partono dall'orologio`() {
    var first: State<Float>? = null
    var second: State<Float>? = null
    compose {
      FluidSkeletonGroup { first = LocalSkeletonPulse.current }
      FluidSkeletonGroup { second = LocalSkeletonPulse.current }
    }
    assertNotNull(first)
    assertNotNull(second)
    assertNotSame(first, second)
  }

  @Test fun `con le animazioni ridotte il gruppo non respira e lo scheletro resta un velo fermo`() {
    var seen: State<Float>? = null
    compose(FluidMotionPolicy(durationScale = 0f)) {
      FluidSkeletonGroup { seen = LocalSkeletonPulse.current }
    }
    assertNull("senza movimento non c'è respiro: `fluidSkeletonAlpha(null)` è il velo fermo", seen)
  }
}
