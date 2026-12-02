package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.foundation.FluidLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.72 (K-09.1 della Fluid Keyboard) · La logica pura dei passi da fare del benvenuto: fin dove si sfoglia, cosa vuol
 * dire una pagina senza `canContinue`, la frase di serie nelle due lingue. Il comportamento nel foglio vero è in
 * `F8p72WelcomeStepsUiTest` del `sample`.
 */
class F8p72WelcomeStepsTest {

  @Test fun senzaPassiDaFareSiSfogliaTutto() {
    assertEquals(4, fluidWelcomeReachable(listOf(true, true, true, true)))
    assertEquals(1, fluidWelcomeReachable(listOf(true)))
  }

  @Test fun ilDitoSiFermaAlPrimoPassoDaFare() {
    // Il passo da fare si vede (il dito ci arriva), quello dopo no.
    assertEquals(2, fluidWelcomeReachable(listOf(true, false, true, true)))
    assertEquals(1, fluidWelcomeReachable(listOf(false, false, true)))
    // L'ultimo passo da fare non toglie niente: c'è già.
    assertEquals(3, fluidWelcomeReachable(listOf(true, true, false)))
  }

  @Test fun unaPaginaSenzaCanContinueVaSempreAvanti() {
    assertTrue(FluidWelcomePage("Benvenuto").allowsContinue())
    var done = false
    val step = FluidWelcomePage("Attiva", canContinue = { done })
    assertFalse(step.allowsContinue())
    done = true
    assertTrue(step.allowsContinue())
  }

  @Test fun laFraseDiSerieSegueLaLingua() {
    assertEquals("Completa questo passo per continuare.", FluidFirstUseLabels.of(FluidLanguage.Italian).stepRequired)
    val english = FluidFirstUseLabels.of(FluidLanguage.English).stepRequired
    assertEquals("Complete this step to continue.", english)
    assertNotEquals(FluidFirstUseLabels().stepRequired, english)
  }

  @Test fun diSerieIlBenvenutoSiSegnaAllApertura() {
    assertEquals(FluidWelcomeSeen.OnShow, FluidWelcomeSeen.entries.first())
  }
}
