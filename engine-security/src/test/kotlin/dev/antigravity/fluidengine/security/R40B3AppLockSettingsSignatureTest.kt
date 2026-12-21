package dev.antigravity.fluidengine.security

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40-B3 · ST-02 · `FluidAppLockSettingsGroup` accetta icone personalizzate (`FluidAppLockSettingsIcons`) in coda
 * preservando la compatibilità binaria completa con le firme R38 (7 parametri) e R39 (8 parametri con `glass`).
 */
class R40B3AppLockSettingsSignatureTest {
  private val owner = Class.forName("dev.antigravity.fluidengine.security.FluidAppLockSettingsKt")

  private val r38Params: List<Class<*>> = listOf(
    FluidAppLock::class.java, Modifier::class.java, String::class.java, List::class.java, Int::class.javaPrimitiveType!!,
    FluidSecurityLabels::class.java, FluidLockAuthenticator::class.java,
  )

  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun groups(): List<Method> = owner.declaredMethods.filter { it.name == "FluidAppLockSettingsGroup" }

  @Test
  fun `esiste FluidAppLockSettingsIcons e la firma pubblica con icons in coda mantiene i ponti R38 e R39`() {
    val iconsClass = runCatching {
      Class.forName("dev.antigravity.fluidengine.security.FluidAppLockSettingsIcons")
    }.getOrNull()
    assertNotNull("manca FluidAppLockSettingsIcons", iconsClass)

    val r38 = groups().filter { realParams(it) == r38Params }
    assertEquals("ponte binario R38 (7 parametri)", 1, r38.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(r38.single().modifiers))

    val r39 = groups().filter { realParams(it) == r38Params + Boolean::class.javaPrimitiveType!! }
    assertEquals("ponte binario R39 (8 parametri con glass)", 1, r39.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(r39.single().modifiers))

    val r40 = groups().filter { realParams(it) == r38Params + Boolean::class.javaPrimitiveType!! + iconsClass!! }
    assertEquals("firma R40-B3 con icons in coda (9 parametri)", 1, r40.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(r40.single().modifiers))
  }
}
