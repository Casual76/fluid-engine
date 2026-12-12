package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.unit.dp
import kotlin.coroutines.EmptyCoroutineContext
import org.junit.Assert.*
import org.junit.Test

class R38P69EdgeTest {
  @Test fun keyboardAndGapAreBothCovered() {
    val registry = FluidScreenBottomEdges()
    val key = Any()
    val field = 48.dp
    val gap = 8.dp
    val nav = 24.dp
    for (ime in listOf(0.dp, 16.dp, 120.dp, 320.dp, 0.dp)) {
      registry.set(key, overlayBottomEdge(field + gap, field, ime, nav))
      val edge = fluidScreenBottomEdge(0.dp, registry.registered)!!
      assertEquals(maxOf(ime, nav) + gap + field, nav + edge.inset)
      assertEquals(field, edge.controlHeight)
    }
    registry.set(key, overlayBottomEdge(0.dp, field, 320.dp, nav))
    assertTrue(registry.registered.isEmpty())
  }

  private class NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
  }

  @Test fun registrationsLeaveWithTheirOverlay() {
    val registry = FluidScreenBottomEdges()
    val recomposer = Recomposer(EmptyCoroutineContext)
    val composition = Composition(NoNodes(), recomposer)
    val lower = FluidScreenBottomEdge(56.dp, 48.dp)
    val upper = FluidScreenBottomEdge(90.dp, 52.dp)
    fun show(edge: FluidScreenBottomEdge?) = composition.setContent {
      CompositionLocalProvider(LocalFluidScreenBottomEdges provides registry) {
        RegisterFluidScreenBottomEdge(lower)
        RegisterFluidScreenBottomEdge(edge)
      }
    }
    try {
      show(upper)
      assertEquals(setOf(lower, upper), registry.registered.toSet())
      show(null)
      assertEquals(listOf(lower), registry.registered.toList())
    } finally {
      composition.dispose()
      recomposer.cancel()
    }
    assertTrue(registry.registered.isEmpty())
  }

  @Test fun publicOverlayRegistration() {
    val methods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidScreenKt").declaredMethods
    assertTrue(methods.any { it.name.startsWith("RegisterFluidScreenBottomEdge-") && it.parameterTypes.take(2) == listOf(Float::class.javaPrimitiveType, Float::class.javaPrimitiveType) })
  }
}
