package dev.antigravity.fluidengine.ui.glass.backdrop

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · punto 2 della review R36 · la chiave di [rememberFluidRuntimeShader] segue anche il livello di API che una build
 * di debug puo' simulare ([FluidGlassDiagnostics.simulateApiLevel]).
 *
 * Prima la chiave era la sola sorgente: lo shader (o il `null`) deciso alla prima composizione restava quello anche
 * quando il livello simulato cambiava, e il KDoc («in una build di debug che simula un Android piu' vecchio anche questo
 * shader manca») valeva solo per le composizioni nuove. Ora, alla ricomposizione dopo il cambio, lo shader e' quello del
 * livello di adesso. Fuori dal debug il livello simulato e' sempre zero e la chiave non cambia mai.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R37RuntimeShaderKeyTest {

  private class NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
  }

  private val fill = """
    uniform float4 color;
    half4 main(float2 coord) { return half4(color); }
  """.trimIndent()

  @After
  fun forget() {
    installSimulatedGlassApiLevel(null)
    FluidAppShaders.resetForTesting()
  }

  @Test
  fun `la chiave segue il livello simulato e lo shader torna quando la simulazione finisce`() {
    val seen = mutableListOf<RuntimeShader?>()
    val clock = BroadcastFrameClock()
    runBlocking(clock) {
      val recomposer = Recomposer(coroutineContext)
      val loop = launch { recomposer.runRecomposeAndApplyChanges() }
      val composition = Composition(NoNodes(), recomposer)
      var tick by mutableIntStateOf(0)
      try {
        composition.setContent {
          tick // la composizione legge `tick`: ogni passo la ricompone
          seen += rememberFluidRuntimeShader(fill)
        }
        // 0: livello vero (35). 1: la build di debug finge Android 12 (AGSL no). 2: la simulazione finisce.
        for (step in 1..2) {
          if (step == 1) installSimulatedGlassApiLevel(32)
          if (step == 2) installSimulatedGlassApiLevel(null)
          tick = step
          Snapshot.sendApplyNotifications()
          repeat(3) { yield() }
          clock.sendFrame(step * 16_000_000L)
          repeat(3) { yield() }
        }
      } finally {
        composition.dispose()
        recomposer.cancel()
        loop.cancel()
      }
    }
    assertEquals("tre composizioni: ${seen.size}", 3, seen.size)
    assertNotNull("al livello vero lo shader c'e'", seen[0])
    assertNull("con Android 12 simulato lo shader manca, anche a composizione gia' viva", seen[1])
    assertNotNull("finita la simulazione lo shader torna", seen[2])
    assertSame("ed e' quello della cache del processo", seen[0], seen[2])
  }
}
