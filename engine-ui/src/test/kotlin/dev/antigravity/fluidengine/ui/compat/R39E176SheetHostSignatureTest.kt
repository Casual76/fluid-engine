package dev.antigravity.fluidengine.ui.compat

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarInlineBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import org.junit.Test

/** E-176 ed E-177. Le app già compilate passano all'host il fondale della pagina. */
class R39E176SheetHostSignatureTest {
  private val end = arrayOf(Composer::class.java, Integer.TYPE, Integer.TYPE)

  @Test fun host() {
    Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostKt").getMethod(
      "FluidGlassModalHost", FluidGlassModalHostState::class.java, GlassBackdropState::class.java, Modifier::class.java, *end,
    )
  }

  @Test fun navigation() {
    val type = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationKt")
    val items = arrayOf(List::class.java, String::class.java, Function1::class.java)
    val common = arrayOf(Modifier::class.java, Function1::class.java)
    val search = arrayOf(Function3::class.java, FluidTabSearchActivation::class.java)
    val body = arrayOf(FluidFloatingTabBarInlineBehavior::class.java, Function3::class.java, *end)
    type.getMethod("FluidAdaptiveNavigation", *items, *common, *body)
    type.getMethod("FluidAdaptiveNavigation", *items, *common, *search, *body)
    type.getMethod("FluidAdaptiveNavigation", *items, FluidAdaptiveNavigationOptions::class.java, *common, *search, *body)
  }
}
