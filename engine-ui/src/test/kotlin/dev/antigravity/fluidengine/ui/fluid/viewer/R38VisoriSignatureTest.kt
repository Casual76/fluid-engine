package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import java.lang.reflect.Method
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · pacchetto 12 (`r38/visori`) · **BREAKING: no.** Le firme della R37 restano nel bytecode di `engine-ui` per chi è
 * compilato contro di lei (regola 3 del piano, a mano):
 *
 * - **E-126** `FluidPagesPreset(…, onPageChange)`: `onPageChange` in coda; la firma di prima resta (nascosta);
 * - **E-127** `FluidPagePassword.encrypted`: un membro di serie della JVM (`default`), che vale `locked`. La prova vera è
 *   [R37ShapedPassword], scritta in Java come la R37 vedeva l'interfaccia: compila e gira solo così.
 */
class R38VisoriSignatureTest {
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  @Test fun `FluidPagesPreset tiene la firma della R37 e aggiunge onPageChange in coda`() {
    val all = Class.forName("dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagesPresetKt").declaredMethods
      .filter { it.name == "FluidPagesPreset" }.map(::realParams)
    val r37 = listOf(FluidViewerContent.Pages::class.java, java.lang.Boolean.TYPE, Modifier::class.java, FluidPagesPresetStrings::class.java)
    assertEquals("due firme: $all", 2, all.size)
    assertTrue("la firma della R37 resta", r37 in all)
    assertTrue("e quella nuova ha onPageChange in coda", (r37 + Function1::class.java) in all)
  }

  @Test fun `encrypted e' un membro di serie, e una sorgente compilata come nella R37 funziona`() = runBlocking {
    assertTrue(FluidPagePassword::class.java.getMethod("getEncrypted").isDefault)
    val old = R37ShapedPassword(true)
    assertTrue("di serie vale locked: chiusa, cifrata", old.encrypted)
    assertTrue(old.unlock("sintetica"))
    assertFalse(old.locked)
    assertFalse("una sorgente della R37 non sa di più dopo lo sblocco", old.encrypted)
  }
}
