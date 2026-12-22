package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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

  /** R39.2 · P-141 · Le firme col corpo in coda della R39.1 restano visibili: chi le chiama per posizione compila ancora. */
  @Test fun trailingBodySignaturesStayVisible() {
    val visible = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidSheetKt").declaredMethods
      .filter { it.name.substringBefore('-') == "FluidAlert" && !it.isSynthetic }
      .map { it.parameterTypes.takeWhile { type -> type != Composer::class.java } }
      .filter { it.last().name.startsWith("kotlin.jvm.functions.Function") }
    assertEquals(listOf(9, 10, 10, 10, 11, 11), visible.map { it.size }.sorted())
  }

  @Suppress("unused")
  @Composable
  private fun callsWrittenByPosition(
    send: () -> Unit,
    icon: ImageVector?,
    actions: List<FluidAlertAction>,
    focus: FluidAlertInitialFocus,
    body: @Composable ColumnScope.() -> Unit,
    itemBody: @Composable ColumnScope.(String) -> Unit,
  ) {
    FluidAlert(send, "a", Modifier, null, actions, true, null, focus, body)
    FluidAlert(send, "a", icon, Modifier, null, actions, true, null, focus, body)
    FluidAlert("x", send, { it }, Modifier, null, { actions }, true, null, focus, itemBody)
    FluidAlert(send, "a", actions = actions) { }
    FluidAlert(send, "a", icon, actions = actions) { }
    FluidAlert("x", send, { it }, actions = { actions }) { }
    FluidAlert(send, "a", actions = actions, dismissOnClickOutside = false) { }
    FluidAlert(send, "a", icon, actions = actions, dismissOnClickOutside = false) { }
    FluidAlert("x", send, { it }, actions = { actions }, dismissOnClickOutside = false) { }
    FluidAlert(send, "a", actions = actions, dismissOnClickOutside = false)
    FluidAlert(send, "a", actions = actions)
  }
}
