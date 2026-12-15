package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPriority
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le firme, inclusi i nomi JVM di Kotlin per Dp e Color, confrontate con la R38. */
class R39E144ToolbarSignatureTest {
  @Test fun tastiDellaR38AncheConValoriDiSerie() {
    val methods = FluidToolbarScope::class.java.declaredMethods
    for ((name, count) in mapOf("button-OkTjGUA" to 17, "text-vmayBhU" to 8, "confirm-qFjXxE8" to 7,
      "primary-V-9fs2A" to 9, "action" to 8, "split" to 9)) {
      val expected = if (name == "split") 2 else 1
      assertEquals(name, expected, methods.count { it.name == name && it.parameterCount == count })
      assertEquals(name, expected, methods.count { it.name == name + "\$default" && it.parameterCount == count + 3 })
    }
  }

  @Test fun schermataEVoceDellaR38() {
    val screen = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidScreenKt").declaredMethods
    assertTrue(screen.any { it.name == "FluidScreen-mUoj0Es" && it.parameterCount == 28 })
    assertEquals(2, screen.count { it.name == "FluidScreenAboveChrome" && it.parameterCount == 29 })
    val voice = FluidSearchTrailing.Companion::class.java.declaredMethods
    assertTrue(voice.any { it.name == "voice" && it.parameterCount == 2 })
    assertTrue(voice.any { it.name == "voice\$default" && it.parameterCount == 5 })
    assertTrue(FluidSearchSpec::class.java.constructors.any { it.parameterCount == 24 })
    assertTrue(FluidSearchSpec::class.java.declaredMethods.any { it.name == "copy" && it.parameterCount == 24 })
  }

  // Anche con la lambda *dentro* le parentesi, l'ultimo argomento della R38 resta il corpo o il menu.
  @androidx.compose.runtime.Composable
  private fun PositionalScreen(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    FluidScreen("Posta", androidx.compose.ui.Modifier, null, null, {}, emptyList(),
      androidx.compose.foundation.lazy.rememberLazyListState(), false, null, 20.dp, 600.dp, 8.dp, 0.dp, null,
      {}, null, null, null, FluidBarMinimizeBehavior.Automatic, true, 2, FluidTopVeilWithIme.Unchanged, content)
  }

  @Test fun menuPerPosizione() {
    val placement = FluidToolbarPlacement.Automatic
    val priority = FluidToolbarPriority.High
    val menu: () -> List<FluidContextAction> = { emptyList() }
    val scope = FluidToolbarScope()
    scope.action("add", FluidIcons.Add, "Aggiungi", {}, placement, priority, false, menu)
    scope.split("edit", "Modifica", {}, "Modifica", null, placement, priority, false, menu)
    scope.split("new", FluidIcons.Add, "Nuovo", {}, null, placement, priority, false, menu)
    assertEquals(3, scope.entries.size)
  }
}
