@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.unione

import androidx.activity.ComponentActivity
import androidx.compose.runtime.MutableState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassBodyKernel
import dev.antigravity.fluidengine.ui.glass.field.GlassDrawInputs
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.glassBodyProbe
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.VetroSulPc
import dev.antigravity.fluidglass.op2.Prova
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/**
 * Se la scheda grafica non ce la fa l'engine abbassa l'ottica del vetro, anche col dito giu'. Le gocce del passo 4 devono restare la stessa forma: lo stesso
 * programma, gli stessi posti, gli stessi ponti. La sabbia li segue coi suoi conti, e se il vetro cambiasse sagoma si staccherebbe dai solchi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class DiscesaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val p by lazy { Prova(compose) }
  private var glass: VetroSulPc? = null

  @After fun stop() { glassBodyProbe = null; glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  /** Posti, differenze di misura e raccordi, tutti in parti della distanza fra due gocce ferme: la risoluzione della cattura non conta. */
  private fun shape(plan: GlassFieldPlan): List<Float> {
    val r = plan.rects
    fun x(i: Int) = r[i * 4]
    fun y(i: Int) = r[i * 4 + 1]
    val unit = hypot(x(3) - x(0), y(3) - y(0))
    return (1 until plan.count).flatMap { listOf((x(it) - x(0)) / unit, (y(it) - y(0)) / unit, (r[it * 4 + 2] - r[2]) / unit) } + (0 until plan.count * (plan.count - 1) / 2).map { plan.pairBlend[it] / unit }
  }

  @Test fun `se il vetro scende di livello sotto il dito restano il programma, i posti e i ponti`() {
    glass = VetroSulPc(); p.show(Step.Split); p.shot().recycle(); p.rest()
    var last: Pair<GlassBodyKernel, List<Float>>? = null
    glassBodyProbe = { _, inputs: GlassDrawInputs -> if (inputs.body.count == 5) last = inputs.kernel to shape(inputs.body) }
    val state = FluidGlassResources.get(compose.activity).renderState(compose.activity.window); val wrong = ArrayList<String>(); val levels = HashSet<String>()
    val from = p.center(1); p.touch { down(from) }; p.frame()
    for (k in 1..32) {
      val level = when { k <= 8 -> GlassOptics.Full; k <= 16 -> GlassOptics.Reduced; k <= 28 -> GlassOptics.Protected; else -> GlassOptics.Full }
      // Gli ultimi passi in basso sono quelli di una scheda debole: solo sfocatura, tinta e filo.
      ReflectionHelpers.getField<MutableState<Boolean>>(state, "lowGpuProfile\$delegate").value = k in 21..28
      state.optics = level
      last = null; p.move(from + Offset(2f * k, -3.4f * k)); p.shot().recycle()
      val (kernel, seen) = checkNotNull(last) { "passo $k, $level: il vetro non si e' disegnato" }; val now = shape(p.field().plan)
      levels += "${state.optics} ${state.simpleGlass}"
      if (kernel != GlassBodyKernel.Pairs) wrong += "passo $k, $level: programma $kernel"
      val far = seen.indices.maxOf { abs(seen[it] - now[it]) }
      if (far > .02f) wrong += "passo $k, $level: la sagoma si scosta di $far"
    }
    p.up(); p.rest()
    println("DISCESA livelli visti: $levels"); assertTrue("livelli visti: $levels", levels.size >= 4)
    assertEquals("", wrong.joinToString("\n"))
  }
}
