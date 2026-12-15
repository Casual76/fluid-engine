package dev.antigravity.fluidengine.security

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · M-162 (Pampa Mail, ENG-F6-01). `FluidAppLockSettingsGroup` prende `glass` in coda, senza rompere chi è già
 * compilato contro la R38: la sua firma JVM (7 parametri veri, più `Composer` e le maschere dei valori di serie) resta nel
 * bytecode, e la firma nuova porta `glass` dopo `authenticator`.
 */
class R39M162AppLockSettingsSignatureTest {
  private val owner = Class.forName("dev.antigravity.fluidengine.security.FluidAppLockSettingsKt")

  /** I 7 parametri veri della R38, nell'ordine. */
  private val r38Params: List<Class<*>> = listOf(
    FluidAppLock::class.java, Modifier::class.java, String::class.java, List::class.java, Int::class.javaPrimitiveType!!,
    FluidSecurityLabels::class.java, FluidLockAuthenticator::class.java,
  )

  /** I parametri veri di un composable: quelli prima del `Composer` che aggiunge il compilatore di Compose. */
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun groups(): List<Method> = owner.declaredMethods.filter { it.name == "FluidAppLockSettingsGroup" }

  @Test
  fun `la firma R38 resta nel bytecode, pubblica e statica`() {
    val old = groups().filter { realParams(it) == r38Params }
    assertEquals("un solo metodo con la firma R38: ${groups().map { realParams(it) }}", 1, old.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(old.single().modifiers))
    assertTrue(java.lang.reflect.Modifier.isStatic(old.single().modifiers))
  }

  @Test
  fun `la firma R38 ha ancora Composer e le maschere dopo i parametri veri`() {
    val old = groups().single { realParams(it) == r38Params }
    val all = old.parameterTypes.toList()
    assertEquals(Composer::class.java, all[r38Params.size])
    val tail = all.drop(r38Params.size + 1)
    assertTrue("dopo il Composer solo int (changed e maschera): $tail", tail.size >= 2 && tail.all { it == Int::class.javaPrimitiveType })
  }

  @Test
  fun `la firma nuova porta glass in coda, dopo authenticator`() {
    val next = groups().filter { realParams(it) == r38Params + Boolean::class.javaPrimitiveType!! }
    assertEquals("un solo metodo con la firma nuova: ${groups().map { realParams(it) }}", 1, next.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(next.single().modifiers))
  }
}
