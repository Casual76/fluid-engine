package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39.2 · P-141 · Le firme di [FluidAlert]: `dismissOnClickOutside` c'e' in tutte le varianti e quelle di prima (R38 e R39.1)
 * restano. Il comportamento, coi tocchi veri, e' in `:sample` (`R392AlertDismissOutsideTest`).
 */
class R392P141AlertSignaturesTest {
  @Test fun `tutte le firme pubbliche di FluidAlert hanno dismissOnClickOutside e conservano R38 e R39_1`() {
    val methods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidSheetKt").declaredMethods
      .filter { it.name.substringBefore('-') == "FluidAlert" }
      .map { it.parameterTypes.takeWhile { type -> type != Composer::class.java } }

    // 4 ponti R38 (senza FluidAlertInitialFocus)
    val r38 = methods.filter { params -> params.none { it == FluidAlertInitialFocus::class.java } }
    assertEquals(listOf(7, 8, 9, 9), r38.map { it.size }.sorted())

    // 7 ponti R39.1 (con FluidAlertInitialFocus, senza Boolean dismissOnClickOutside dopo initialFocus)
    val withFocus = methods.filter { params -> params.any { it == FluidAlertInitialFocus::class.java } }
    val r391 = withFocus.filter { params ->
      val idx = params.indexOf(FluidAlertInitialFocus::class.java)
      params.getOrNull(idx + 1) != java.lang.Boolean.TYPE
    }
    val r392 = withFocus.filter { params ->
      val idx = params.indexOf(FluidAlertInitialFocus::class.java)
      params.getOrNull(idx + 1) == java.lang.Boolean.TYPE
    }
    assertEquals("devono restare tutti i 7 ponti R39.1", 7, r391.size)
    assertEquals("devono esserci tutte le 7 varianti pubbliche R39.2", 7, r392.size)
    r391.forEach { old ->
      val idx = old.indexOf(FluidAlertInitialFocus::class.java)
      val expected = old.take(idx + 1) + java.lang.Boolean.TYPE + old.drop(idx + 1)
      assertTrue("manca la variante R39.2 per $old", r392.any { it == expected })
    }
  }
}
