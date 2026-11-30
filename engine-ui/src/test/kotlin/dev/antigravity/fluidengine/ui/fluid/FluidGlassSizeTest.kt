package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidGlassSizeTest {

  @Test
  fun lensIs40And46And54Dp() {
    assertEquals(40.dp, FluidGlassSize.Compact.lens)
    assertEquals(46.dp, FluidGlassSize.Regular.lens)
    assertEquals(54.dp, FluidGlassSize.Large.lens)
  }

  @Test
  fun theDefaultSizeIsTheOneEveryCallerAlreadyHas() {
    // Aggiungere una taglia non cambia quella di sempre: 44 dp di vetro nel riquadro da 48 per il
    // tasto tondo, 48 dp di altezza per quello con il testo.
    assertEquals(FluidGlassIconLensSize, FluidGlassSize.Regular.lens)
    assertEquals(FluidGlassIconTouchTargetSize, FluidGlassSize.Regular.touchTarget)
    assertEquals(FluidGlassButtonHeight, FluidGlassSize.Regular.buttonHeight)
  }

  @Test
  fun theTouchTargetIsNeverBelow48DpWhateverTheSize() {
    FluidGlassSize.entries.forEach { size ->
      assertTrue("$size: ${size.touchTarget}", size.touchTarget >= 48.dp)
      assertTrue("$size: il riquadro non puo' essere piu' piccolo del vetro", size.touchTarget >= size.lens)
    }
    assertEquals(48.dp, FluidGlassSize.Compact.touchTarget)
    // Oltre i 48 dp il vetro e' il proprio bersaglio: nessun riquadro in piu' attorno a una lente da 54.
    assertEquals(54.dp, FluidGlassSize.Large.touchTarget)
  }

  @Test
  fun aTextButtonIsAtLeastAsTallAsTheIconLensOfTheSameSize() {
    FluidGlassSize.entries.forEach { size ->
      assertTrue("$size", size.buttonHeight >= size.lens)
    }
  }

  @Test
  fun theLabelPaddingAndTheLeadingIconGrowWithTheHeight() {
    val sizes = FluidGlassSize.entries.sortedBy { it.buttonHeight.value }
    sizes.zipWithNext().forEach { (smaller, larger) ->
      assertTrue("$smaller -> $larger", smaller.buttonPadding <= larger.buttonPadding)
      assertTrue("$smaller -> $larger", smaller.buttonLeading <= larger.buttonLeading)
    }
  }

  @Test
  fun theIconSitsAtSixTenthsOfTheLens() {
    // Cambio voluto della 4.0, non un test piegato: fino alla 3.x l'icona era a meta' del vetro (20, 22, 27 dp) e R6
    // ha misurato che cosi' la sagoma riempiva 0,37 del tasto contro 0,44-0,48 di Apple. A 0,6 del vetro la sagoma
    // (0,75 del riquadro) sta a 0,44 (piano «iOS in Android», sezione 2 e F1A.11).
    assertEquals(24.dp, FluidGlassSize.Compact.iconSize)
    assertEquals(28.dp, FluidGlassSize.Regular.iconSize)
    assertEquals(32.dp, FluidGlassSize.Large.iconSize)
    // La stessa regola che il tasto da' alle icone dentro di lui, e quella delle azioni della barra.
    FluidGlassSize.entries.forEach { assertEquals("$it", FluidMetrics.iconSizeIn(it.lens), it.iconSize) }
    assertEquals(FluidMetrics.BarIconSize, FluidGlassSize.Regular.iconSize)
  }

  @Test
  fun theRoundButtonGrowsLibrePodsOnTheSizesUpToTheTouchTarget() {
    // La crescita di un tasto tondo e' una frazione (LibrePods: x1,5) finche' il tetto non entra in
    // gioco, e il tetto (24 dp in tutto) sta al bersaglio minimo del tocco: le taglie che l'engine ha
    // sempre avuto, 40 e 44 dp, sono intere come prima.
    listOf(FluidGlassSize.Compact, FluidGlassSize.Regular).forEach { size ->
      val growth = fluidPressGrowth(FluidPressFeedback.ExpandRound, size.lens.value, size.lens.value, dp = 1f)
      assertEquals("$size", RoundMaxScale, growth, 0.0001f)
      val peak = size.lens.value * (1f + growth)
      assertEquals("$size", size.lens.value * 1.5f, peak, 0.001f)
    }
  }

  @Test
  fun theRoundButtonAboveTheTouchTargetGrowsByTheCapAndNoMore() {
    // Large e' da 54 dp: oltre i 48 il 50% (27 dp) e' piu' del tetto (24), e il tasto arriva a 78 dp.
    val large = FluidGlassSize.Large.lens.value
    val growth = fluidPressGrowth(FluidPressFeedback.ExpandRound, large, large, dp = 1f)
    assertEquals(RoundLongSideCapDp / large, growth, 0.0001f)
    assertEquals(large + RoundLongSideCapDp, large * (1f + growth), 0.001f)
    // E nessuna taglia fa invadere piu' di 12 dp per lato.
    FluidGlassSize.entries.forEach { size ->
      val g = fluidPressGrowth(FluidPressFeedback.ExpandRound, size.lens.value, size.lens.value, dp = 1f)
      assertTrue("$size", size.lens.value * g / 2f <= RoundLongSideCapDp / 2f + 0.0001f)
    }
  }

  @Test
  fun theCapSitsAtTheMinimumTouchTarget() {
    // Il numero non e' libero: e' il piu' piccolo che lascia intere le taglie che c'erano (50% di 48).
    assertEquals(FluidGlassIconTouchTargetSize.value * RoundMaxScale, RoundLongSideCapDp, 0.0001f)
  }

  @Test
  fun buttonSizesHaveTheGlassHeights() {
    // R6 C4b (scelta di Alessio del 30/11): il pieno e il vetro della stessa taglia sono alti uguali, come `controlSize` di
    // SwiftUI. Prima 50, 42 e 32 dp (MyCloud: "l'engine Medium e' 42 dp"); per un foglio c'e' sempre Large.
    assertEquals(54.dp, FluidButtonDefaults.height(FluidButtonSize.Large))
    assertEquals(48.dp, FluidButtonDefaults.height(FluidButtonSize.Medium))
    assertEquals(40.dp, FluidButtonDefaults.height(FluidButtonSize.Small))
    for (size in FluidGlassSize.entries) {
      assertEquals("$size", size.buttonHeight, FluidButtonDefaults.height(FluidButtonDefaults.sizeFor(size)))
    }
    assertTrue(
      FluidButtonDefaults.horizontalPadding(FluidButtonSize.Large) >
        FluidButtonDefaults.horizontalPadding(FluidButtonSize.Medium),
    )
  }
}
