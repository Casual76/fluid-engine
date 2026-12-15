package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composer
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · **FY-65** (Fluidify) · Le firme di `rememberFluidEdgeOverscroll`: quella di prima (`canScroll: () -> Boolean`,
 * di serie `{ true }`) resta nel bytecode com'era, con la maschera dei valori di serie; accanto arrivano le tre nuove, che
 * prendono lo stato dello scorrimento (`LazyListState`, `LazyGridState`, `ScrollState`) senza valori di serie.
 */
class R39FY65EdgeOverscrollSignatureTest {
  private val owner = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidOverscrollKt")

  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun overloads(): List<Method> = owner.declaredMethods.filter { it.name == "rememberFluidEdgeOverscroll" }

  private fun single(params: List<Class<*>>): Method {
    val found = overloads().filter { realParams(it) == params }
    assertEquals("un solo metodo con $params: ${overloads().map { realParams(it) }}", 1, found.size)
    val method = found.single()
    assertTrue(Modifier.isPublic(method.modifiers) && Modifier.isStatic(method.modifiers))
    assertEquals(FluidEdgeOverscrollState::class.java, method.returnType)
    return method
  }

  @Test fun `la firma di prima resta, con Composer, changed e la maschera del valore di serie`() {
    val old = single(listOf(Function0::class.java))
    val tail = old.parameterTypes.toList().drop(2)
    assertEquals(Composer::class.java, old.parameterTypes[1])
    assertEquals("dopo il Composer: changed e la maschera di canScroll", listOf(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType), tail)
  }

  @Test fun `le tre firme nuove prendono lo stato dello scorrimento`() {
    for (state in listOf(LazyListState::class.java, LazyGridState::class.java, ScrollState::class.java)) {
      val method = single(listOf(state))
      // Nessun valore di serie: dopo il Composer solo `changed`.
      assertEquals("$state: dopo il Composer solo changed", listOf(Int::class.javaPrimitiveType), method.parameterTypes.toList().drop(2))
    }
  }

  @Test fun `quattro firme in tutto`() {
    assertEquals(overloads().map { realParams(it) }.toString(), 4, overloads().size)
  }
}
