package dev.antigravity.fluidengine.ui.theme

import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** F8.48 (M-55, Pampa Mail) · La policy che `FluidTheme` dà al contenuto, e la scala delle durate di Compose. */
class F8p48ThemeMotionPolicyTest {

  private fun system(scale: Float) = FluidMotionPolicy(durationScale = scale, clockScale = scale)

  @Test
  fun `una scala intermedia del sistema arriva al contenuto`() {
    for (scale in listOf(0.5f, 1.5f, 2f, 10f)) {
      val policy = fluidThemeMotionPolicy(FluidMotionPolicy.Default, system(scale), false, true)
      assertEquals(scale, policy.durationScale, 0f)
      assertEquals("Compose mette già la scala nei suoi AnimationSpec", 1f, policy.specScale, 0f)
    }
  }

  @Test
  fun `spenta dall'app resta 1, ma lo zero vale sempre`() {
    assertSame(FluidMotionPolicy.Default, fluidThemeMotionPolicy(FluidMotionPolicy.Default, system(0.5f), false, false))
    assertEquals(true, fluidThemeMotionPolicy(FluidMotionPolicy.Default, system(0f), false, false).reducedMotion)
    assertEquals(true, fluidThemeMotionPolicy(FluidMotionPolicy.Default, system(0.5f), true, false).reducedMotion)
  }

  @Test
  fun `a scala 1 il tema non cambia niente`() {
    assertSame(FluidMotionPolicy.Default, fluidThemeMotionPolicy(FluidMotionPolicy.Default, system(1f), false, true))
  }

  @Test
  fun `una policy di fuori vince sulle scale intermedie, non sullo zero`() {
    val outer = FluidMotionPolicy(durationScale = 3f)
    assertSame(outer, fluidThemeMotionPolicy(outer, system(0.5f), false, true))
    assertEquals(true, fluidThemeMotionPolicy(outer, system(0f), false, true).reducedMotion)
    // Un tema dentro un tema: quello di fuori ha già dato la scala, quello di dentro la tiene.
    val fromOuterTheme = system(0.5f)
    assertSame(fromOuterTheme, fluidThemeMotionPolicy(fromOuterTheme, system(0.5f), false, true))
  }

  @Test
  fun `la scala delle durate di Compose`() {
    assertEquals(1f, FluidMotionPolicy.Default.specScale, 0f)
    assertEquals("una policy fatta a mano è tempo in più", 2f, FluidMotionPolicy(durationScale = 2f).specScale, 0f)
    assertEquals(0f, FluidMotionPolicy(durationScale = 0f).specScale, 0f)
    assertEquals(0f, system(0f).specScale, 0f)
    assertEquals(1f, system(0.5f).specScale, 0f)
  }
}
