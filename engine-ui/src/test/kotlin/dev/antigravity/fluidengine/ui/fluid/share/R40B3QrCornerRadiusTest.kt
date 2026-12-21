package dev.antigravity.fluidengine.ui.fluid.share

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import java.lang.reflect.Method
import kotlin.math.floor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40-B3 · ST-03 · Verifica pura della formula di arrotondamento [fluidQrCornerRadiusPx] (mai invasione della quiet zone
 * di 4 moduli su nessuna versione QR) e compatibilità binaria ABI di `FluidQrCode`.
 */
class R40B3QrCornerRadiusTest {
  @Test fun `il raggio effettivo non invade mai la zona vuota di 4 moduli`() {
    for (matrixSize in listOf(21, 25, 33, 45, 57, 177)) {
      for (side in listOf(120f, 200f, 280f, 512f)) {
        val requested = 60f // molto più grande del consentito, deve essere limitato
        val radius = fluidQrCornerRadiusPx(side, matrixSize, requested)
        val total = matrixSize + FluidQrQuietZone * 2
        val quietPx = floor(FluidQrQuietZone * side / total.toDouble()).toFloat()
        val edgeReach = (1f + ContinuousCornerShape.IosSmoothing) * radius
        assertTrue(
          "matrix=$matrixSize side=$side: reach=$edgeReach deve restare <= quietPx=$quietPx",
          edgeReach <= quietPx,
        )
        assertTrue("raggio non negativo", radius >= 0f)
      }
    }
    assertEquals(0f, fluidQrCornerRadiusPx(0f, 21, 12f), 0f)
    assertEquals(0f, fluidQrCornerRadiusPx(Float.NaN, 21, 12f), 0f)
    assertEquals(0f, fluidQrCornerRadiusPx(Float.POSITIVE_INFINITY, 21, 12f), 0f)
    assertEquals(0f, fluidQrCornerRadiusPx(200f, 21, 0f), 0f)
    assertEquals(0f, fluidQrCornerRadiusPx(200f, 21, -5f), 0f)
    assertEquals(0f, fluidQrCornerRadiusPx(200f, 21, Float.NaN), 0f)
  }

  @Test fun `la firma precedente a 5 parametri di FluidQrCode resta nel bytecode accanto a quella nuova`() {
    val owner = Class.forName("dev.antigravity.fluidengine.ui.fluid.share.FluidQrKt")
    fun realParams(method: Method): List<Class<*>> {
      val all = method.parameterTypes.toList()
      val composer = all.indexOf(Composer::class.java)
      return if (composer < 0) all else all.subList(0, composer)
    }
    val methods = owner.declaredMethods.filter { it.name.startsWith("FluidQrCode") }
    val legacyParams = listOf(
      FluidQrMatrix::class.java, String::class.java, Modifier::class.java,
      Long::class.javaPrimitiveType!!, Long::class.javaPrimitiveType!!,
    )
    val nextParams = legacyParams + Float::class.javaPrimitiveType!!
    assertEquals("ponte binario a 5 parametri: ${methods.map { it.name to realParams(it) }}", 1, methods.count { realParams(it) == legacyParams })
    assertEquals("firma nuova a 6 parametri con cornerRadius: ${methods.map { it.name to realParams(it) }}", 1, methods.count { realParams(it) == nextParams })
  }
}
