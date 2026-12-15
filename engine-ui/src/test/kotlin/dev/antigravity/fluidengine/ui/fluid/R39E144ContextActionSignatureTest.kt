package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.vector.ImageVector
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · E-144 · `FluidContextAction` prende `disabledReason: String? = null` **prima** di `onClick` (la lambda in coda resta
 * l'azione), e un binario compilato sulla R38 continua a trovare tutto quello che chiamava: il costruttore a undici (e la
 * sua variante coi valori di serie), quello a sette della 3.x, `copy` e `copy$default` a undici, e `component1`…`component11`
 * coi tipi di prima (l'undicesimo e' ancora `onClick`). Il campo nuovo e' `component12`.
 *
 * Solo riflessione: la prova compila anche sulla base `2f13ea06d`, dove le firme nuove non ci sono e i controlli cadono.
 */
class R39E144ContextActionSignatureTest {
  private val type = FluidContextAction::class.java
  private val f0 = Function0::class.java
  private val bool = Boolean::class.javaPrimitiveType!!
  private val int = Int::class.javaPrimitiveType!!
  private val str = String::class.java
  private val list = List::class.java
  private val leading = FluidContextLeading::class.java
  private val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")

  /** I dieci campi prima di `onClick` nella R38: label, icon, destructive, enabled, startsSection, selected, subtitle, children, keepsMenuOpen, leading. */
  private val r38Fields: List<Class<*>> = listOf(str, ImageVector::class.java, bool, bool, bool, bool, str, list, bool, leading)
  private val r38 = r38Fields + f0
  private val r39 = r38Fields + str + f0

  private fun constructor(vararg params: Class<*>) = runCatching { type.getDeclaredConstructor(*params) }.getOrNull()
  private fun method(name: String, vararg params: Class<*>) = runCatching { type.getDeclaredMethod(name, *params) }.getOrNull()

  @Test fun `i costruttori della R38 e della 3x restano pubblici`() {
    val eleven = constructor(*r38.toTypedArray())
    assertNotNull("il costruttore a undici della R38", eleven)
    assertTrue(Modifier.isPublic(eleven!!.modifiers))
    assertNotNull("la sua variante coi valori di serie (maschera + marcatore)", constructor(*(r38 + int + marker).toTypedArray()))
    val seven = constructor(str, ImageVector::class.java, bool, bool, bool, bool, f0)
    assertNotNull("il costruttore a sette della 3.x", seven)
    assertTrue(Modifier.isPublic(seven!!.modifiers))
  }

  @Test fun `il costruttore nuovo porta disabledReason prima di onClick`() {
    val twelve = constructor(*r39.toTypedArray())
    assertNotNull("il costruttore a dodici, con disabledReason prima di onClick", twelve)
    assertTrue(Modifier.isPublic(twelve!!.modifiers))
    assertNotNull("e la sua variante coi valori di serie", constructor(*(r39 + int + marker).toTypedArray()))
    assertNotNull("il campo si legge", method("getDisabledReason"))
  }

  @Test fun `copy della R38 resta, accanto a quella nuova`() {
    val old = method("copy", *r38.toTypedArray())
    assertNotNull("copy a undici della R38", old)
    assertEquals(type, old!!.returnType)
    val oldDefault = runCatching {
      type.getDeclaredMethod("copy\$default", type, *r38.toTypedArray(), int, Any::class.java)
    }.getOrNull()
    assertNotNull("copy\$default a undici della R38", oldDefault)
    assertTrue(Modifier.isStatic(oldDefault!!.modifiers))
    assertNotNull("copy a dodici", method("copy", *r39.toTypedArray()))
  }

  @Test fun `componentN ha i tipi della R38 e il campo nuovo e' il dodicesimo`() {
    val expected = r38
    for ((i, t) in expected.withIndex()) {
      val m = method("component${i + 1}")
      assertNotNull("component${i + 1}", m)
      assertEquals("component${i + 1} ha il tipo della R38", t, m!!.returnType)
    }
    val twelfth = method("component12")
    assertNotNull("component12 e' disabledReason", twelfth)
    assertEquals(str, twelfth!!.returnType)
  }
}
