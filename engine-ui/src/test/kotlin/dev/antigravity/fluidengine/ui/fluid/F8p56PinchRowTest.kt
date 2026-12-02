package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * F8.56 · E-39 di Pampa Archive: un'app riconosce le file di `fluidPinchRows` dalla chiave di un item della lista, con
 * [fluidPinchRowOf], senza leggere la forma della chiave (che resta dell'engine).
 */
class F8p56PinchRowTest {
  @Test
  fun `E-39 - la chiave di una fila dice colonne, fila e primo elemento`() {
    for (columns in 1..9) {
      for (row in listOf(0, 1, 7, 1999)) {
        val found = fluidPinchRowOf(FluidPinchColumnsState.rowKey(columns, row))
        assertEquals(FluidPinchRow(columns, row), found)
        assertEquals(row * columns, found?.firstIndex)
      }
    }
  }

  @Test
  fun `E-39 - gli altri item della pagina non sono file`() {
    val others = listOf<Any?>(
      null, 0, 17L, "", "titolo", "i:foto", "r:3:5", "fluid-pinch-row", "fluid-pinch-row:", "fluid-pinch-row:3",
      "fluid-pinch-row:3:4:5", "fluid-pinch-row:x:1", "fluid-pinch-row:3:y", "fluid-pinch-row:0:1",
      "fluid-pinch-row:3:-1", "una fluid-pinch-row:3:1",
    )
    for (key in others) assertNull("non è una fila: $key", fluidPinchRowOf(key))
  }
}
