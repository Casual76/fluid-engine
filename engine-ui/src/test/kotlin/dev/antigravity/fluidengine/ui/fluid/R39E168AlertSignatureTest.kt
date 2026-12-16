package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class R39E168AlertSignatureTest {
  @Test fun previousDescriptorsAndNewTrailingOption() {
    for ((name, arities) in listOf("FluidSheet" to listOf(7, 8, 9, 9), "FluidPromptAlert" to listOf(15))) {
      val methods = Class.forName("dev.antigravity.fluidengine.ui.fluid.${name}Kt").declaredMethods
        .filter { it.name.substringBefore('-') == if (name == "FluidSheet") "FluidAlert" else name }
        .map { it.parameterTypes.takeWhile { type -> type != Composer::class.java } }
      val old = methods.filter { params -> params.none { it.simpleName == "FluidAlertInitialFocus" } }
      assertEquals(arities, old.map { it.size }.sorted())
      old.forEach { args ->
        assertTrue("opzione in coda a $args", methods.any {
          it.dropLast(1) == args && it.last().simpleName == "FluidAlertInitialFocus"
        })
      }
    }
  }
}
