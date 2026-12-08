package dev.antigravity.fluidengine.ui.glass.backdrop

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R36 · FW-09 (FluidWeather) · [rememberFluidRuntimeShader]: lo shader AGSL di un'app, compilato una volta per processo e
 * ricordato nella composizione.
 *
 *  - sotto Android 13 e' `null` (il chiamante prende il suo ramo senza AGSL);
 *  - da Android 13 la stessa sorgente da' **la stessa istanza**: fra due chiamate, fra due punti della composizione e fra
 *    una ricomposizione e l'altra (niente compilazioni nuove);
 *  - una sorgente che il compilatore rifiuta e' `null`, una volta sola (non si riprova a ogni chiamata).
 *
 * Robolectric compila davvero l'AGSL solo con la grafica nativa: le prove da API 33 la chiedono.
 */
@RunWith(RobolectricTestRunner::class)
class R36CloseL2RuntimeShaderTest {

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

  private val gradient = """
    uniform float2 size;
    half4 main(float2 coord) { return half4(coord.x / size.x, coord.y / size.y, 0.0, 1.0); }
  """.trimIndent()

  @After
  fun forget() {
    FluidAppShaders.resetForTesting()
  }

  /** Compone [content] una volta, ricompone a ogni passo di [steps], poi chiude tutto. */
  private fun recomposing(steps: Int, content: @Composable (tick: Int) -> Unit, step: (Int) -> Unit = {}) {
    val clock = BroadcastFrameClock()
    runBlocking(clock) {
      val recomposer = Recomposer(coroutineContext)
      val loop = launch { recomposer.runRecomposeAndApplyChanges() }
      val composition = Composition(NoNodes(), recomposer)
      var tick by mutableIntStateOf(0)
      try {
        composition.setContent { content(tick) }
        repeat(steps) { i ->
          step(i)
          tick = i + 1
          Snapshot.sendApplyNotifications()
          repeat(3) { yield() }
          clock.sendFrame(i * 16_000_000L)
          repeat(3) { yield() }
        }
      } finally {
        composition.dispose()
        recomposer.cancel()
        loop.cancel()
      }
    }
  }

  @Test
  @Config(sdk = [32])
  fun `FW-09 sotto Android 13 lo shader e' null, anche nella composizione`() {
    assertNull(fluidRuntimeShaderOrNull(fill))
    val seen = mutableListOf<RuntimeShader?>()
    recomposing(steps = 1, content = { _ -> seen += rememberFluidRuntimeShader(fill) })
    assertTrue(seen.isNotEmpty())
    assertTrue(seen.all { it == null })
  }

  @Test
  @Config(sdk = [35])
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `FW-09 da Android 13 la stessa sorgente e' la stessa istanza fra due chiamate`() {
    val first = fluidRuntimeShaderOrNull(fill)
    assertNotNull(first)
    assertSame(first, fluidRuntimeShaderOrNull(fill))
    // La cache e' quella dell'engine: chi passa da RuntimeShaderCache riceve la stessa istanza.
    assertSame(first, RuntimeShaderCacheImpl().obtainRuntimeShader("qualunque", fill))
    // Una sorgente diversa, uno shader diverso; e lo shader e' usabile come quello di Android.
    val other = fluidRuntimeShaderOrNull(gradient)
    assertNotSame(first, other)
    other!!.setFloatUniform("size", 10f, 20f)
    assertNotNull(other.asAndroidRuntimeShader())
  }

  @Test
  @Config(sdk = [35])
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `FW-09 la composizione non ricompila a ogni ricomposizione e cambia solo con la sorgente`() {
    val seen = mutableListOf<Pair<Int, RuntimeShader?>>()
    var source by mutableStateOf(fill)
    recomposing(
      steps = 4,
      content = { tick -> seen += tick to rememberFluidRuntimeShader(source) },
      step = { i -> if (i == 2) source = gradient },
    )
    // Una composizione e quattro ricomposizioni: il contenuto legge `tick`, che cambia a ogni passo.
    assertEquals("ricomposizioni: ${seen.map { it.first }}", listOf(0, 1, 2, 3, 4), seen.map { it.first })
    val shaders = seen.map { it.second }
    assertTrue(shaders.all { it != null })
    // Prima del cambio di sorgente: sempre la stessa istanza.
    assertSame(shaders[0], shaders[1])
    assertSame(shaders[0], shaders[2])
    // Dopo: l'altra, e di nuovo la stessa.
    assertNotSame(shaders[0], shaders[3])
    assertSame(shaders[3], shaders[4])
    assertSame(shaders[3], fluidRuntimeShaderOrNull(gradient))
  }

  @Test
  @Config(sdk = [35])
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `FW-09 una sorgente rifiutata e' null, e non si ricompila a ogni chiamata`() {
    var attempts = 0
    val refusing: (String) -> RuntimeShader = {
      attempts++
      throw IllegalArgumentException("error: 1: rifiutata apposta dal test")
    }
    assertNull(fluidRuntimeShaderOrNull("rotto", supported = true, compile = refusing))
    assertNull(fluidRuntimeShaderOrNull("rotto", supported = true, compile = refusing))
    assertEquals(1, attempts)
    // Il compilatore vero: una sorgente che non e' AGSL e' null, non un crash della composizione.
    assertNull(fluidRuntimeShaderOrNull("half4 main(float2 c) { return nonEsiste; }"))
  }
}
