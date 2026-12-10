package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composer
import androidx.compose.ui.text.AnnotatedString
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · pacchetto 4 (`r38/interfaccia-1`). Le firme di prima restano nel bytecode, per chi è già compilato contro la R37 e non
 * si ricompila: non c'è nessun controllo automatico della compatibilità binaria (regola 3 del piano), la prova è a mano.
 *
 * - **E-132** `FluidPasswordField(…, labels, autofill)`: `autofill` in coda; la firma di prima resta.
 * - **P-57** `FluidSidebarRow(label: AnnotatedString, …)`: una terza firma; le due con `String` restano, identiche.
 * - **P-56** `FluidSearchSpec.onClose`: 24º campo, con i ponti a 22 e a 23 campi (costruttore, `copy`, `componenteN`), e i
 *   preset `search` e `findInPage` con le firme di prima.
 */
class R38InterfacciaSignatureTest {
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  /**
   * Il nome di un composable con un parametro di classe `value` (`ImeAction`, `Dp`) ha un suffisso del compilatore
   * (`FluidPasswordField-abc123`): si riconosce dal prefisso. I metodi **nascosti** (`@Deprecated(HIDDEN)`) sono sintetici
   * ma ci sono, e sono quelli che un binario di prima chiama: non si filtrano.
   */
  private fun composables(file: String, name: String): List<List<Class<*>>> =
    Class.forName("dev.antigravity.fluidengine.ui.fluid.$file").declaredMethods
      .filter { (it.name == name || it.name.startsWith("$name-")) && !it.name.endsWith("\$default") }.map(::realParams)

  // --- E-132 ----------------------------------------------------------------------------------------------------

  @Test fun `FluidPasswordField tiene la firma della R37 e aggiunge autofill in coda`() {
    val all = composables("FluidPasswordFieldKt", "FluidPasswordField")
    val newest = all.maxByOrNull { it.size }!!
    val r37 = newest.dropLast(1)
    assertEquals("autofill è un boolean", java.lang.Boolean.TYPE, newest.last())
    assertEquals("la firma della R37 resta, con i suoi parametri veri", 1, all.count { it == r37 })
    assertEquals("e quella nuova ne ha uno solo di più", 2, all.size)
    assertEquals("la R37 finisce con le parole (labels)", FluidSpecialFieldLabels::class.java, r37.last())
  }

  // --- P-57 -----------------------------------------------------------------------------------------------------

  @Test fun `FluidSidebarRow ha tre firme - le due con String della R37 e quella con AnnotatedString`() {
    val all = composables("FluidSidebarKt", "FluidSidebarRow")
    val strings = all.filter { it.first() == String::class.java }
    val annotated = all.filter { it.first() == AnnotatedString::class.java }
    assertEquals("le due firme con String di prima", 2, strings.size)
    assertEquals("la nuova", 1, annotated.size)
    val v31 = strings.maxByOrNull { it.size }!!
    assertEquals("la nuova è la 3.1.0 con l'etichetta al posto di String", listOf<Class<*>>(AnnotatedString::class.java) + v31.drop(1), annotated.single())
    assertEquals("l'ultimo parametro di tutte è la lambda dei menu", Function0::class.java, annotated.single().last())
    assertEquals(Function0::class.java, strings.minByOrNull { it.size }!!.last())
    assertEquals(Function0::class.java, v31.last())
  }

  // --- P-56 -----------------------------------------------------------------------------------------------------

  @Test fun `i quattro motivi sono distinti, stabili e si scrivono come i valori di un enum`() {
    val all = listOf(FluidSearchCloseReason.Cancel, FluidSearchCloseReason.Submit, FluidSearchCloseReason.KeyboardDismissed, FluidSearchCloseReason.Back)
    assertEquals(4, all.toSet().size)
    assertSame(FluidSearchCloseReason.Cancel, FluidSearchCloseReason.Cancel)
    assertEquals("FluidSearchCloseReason.Cancel", FluidSearchCloseReason.Cancel.toString())
    assertEquals("FluidSearchCloseReason.KeyboardDismissed", FluidSearchCloseReason.KeyboardDismissed.toString())
  }

  @Test fun `i motivi sono Serializable e una copia deserializzata e' lo stesso valore`() {
    for (reason in listOf(FluidSearchCloseReason.Cancel, FluidSearchCloseReason.Submit, FluidSearchCloseReason.KeyboardDismissed, FluidSearchCloseReason.Back)) {
      val bytes = java.io.ByteArrayOutputStream().also { out -> java.io.ObjectOutputStream(out).use { it.writeObject(reason) } }.toByteArray()
      val back = java.io.ObjectInputStream(java.io.ByteArrayInputStream(bytes)).use { it.readObject() }
      assertSame("$reason dopo un giro di serializzazione", reason, back)
    }
  }

  @Test fun `FluidSearchSpec tiene i costruttori a 22 e 23 campi e aggiunge quello a 24`() {
    val spec = FluidSearchSpec::class.java
    val ctors = spec.constructors.map { it.parameterTypes.toList() }.filterNot { it.lastOrNull()?.name?.endsWith("DefaultConstructorMarker") == true }
    val newest = ctors.maxByOrNull { it.size }!!
    assertEquals(24, newest.size)
    assertEquals("l'ultimo è onClose, una lambda", Function1::class.java, newest.last())
    assertTrue("il costruttore a 23 campi della R36 (con onCloseClick)", newest.dropLast(1) in ctors)
    assertTrue("il costruttore a 22 campi della R35", newest.dropLast(2) in ctors)
  }

  @Test fun `FluidSearchSpec tiene copy a 22 e 23 campi e componenti fino al 24`() {
    val spec = FluidSearchSpec::class.java
    val copies = spec.methods.filter { it.name == "copy" }.map { it.parameterTypes.toList() }
    val newest = copies.maxByOrNull { it.size }!!
    assertEquals(24, newest.size)
    assertTrue(newest.dropLast(1) in copies)
    assertTrue(newest.dropLast(2) in copies)
    for (n in 1..24) assertNotNull("component$n", spec.methods.firstOrNull { it.name == "component$n" })
  }

  @Test fun `FluidSearchSpec con onClose - uguaglianza, hash, testo e copia`() {
    val close: (FluidSearchCloseReason) -> Unit = {}
    val base = FluidSearchSpec("a", {})
    assertNull(base.onClose)
    val with = base.copy(onClose = close)
    assertSame(close, with.onClose)
    assertNotEquals(base, with)
    assertEquals(with, base.copy(onClose = close))
    assertEquals(with.hashCode(), base.copy(onClose = close).hashCode())
    assertTrue(with.toString().contains("onClose="))
    // Le copie senza il parametro lo tengono.
    assertSame(close, with.copy(query = "b").onClose)
    assertSame(close, with.component24())
    // Il preset lo prende per nome, in coda.
    assertSame(close, FluidSearchSpec.search("", {}, onClose = close).onClose)
    assertSame(close, FluidSearchSpec.findInPage("", {}, FluidSearchNavigation(0, 0, {}, {}), false, {}, onClose = close).onClose)
  }

  @Test fun `i preset search e findInPage tengono le firme della R35 e della R36`() {
    val companion = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec\$Companion")
    val search = companion.declaredMethods.filter { it.name == "search" }.map { it.parameterTypes.size }.sorted()
    assertEquals("search: R35 (14), R36 (15), R38 (16)", listOf(14, 15, 16), search)
    val find = companion.declaredMethods.filter { it.name == "findInPage" }.map { it.parameterTypes.size }.sorted()
    assertEquals("findInPage: R35 (6), R36 (7), R38 (8)", listOf(6, 7, 8), find)
  }

  @Test fun `senza onClose la ✕ e l'invio sono quelli di prima`() {
    val log = mutableListOf<String>()
    val spec = FluidSearchSpec("a", {}, onCloseClick = { log += "croce" })
    fluidSearchCloseKey(spec) { log += "chiusa" }
    assertEquals(listOf("croce", "chiusa"), log)
  }

  @Test fun `la chiusura dice il motivo prima di chiudere`() {
    val log = mutableListOf<String>()
    val spec = FluidSearchSpec("a", {}, onCloseClick = { log += "croce" }, onClose = { log += "motivo:$it" })
    fluidSearchClose(spec, FluidSearchCloseReason.Cancel) { log += "chiusa" }
    fluidSearchClose(spec, FluidSearchCloseReason.Back) { log += "chiusa" }
    assertEquals(listOf("motivo:FluidSearchCloseReason.Cancel", "chiusa", "motivo:FluidSearchCloseReason.Back", "chiusa"), log)
  }

  @Test fun `la croce chiama onCloseClick, poi onClose con Cancel, poi chiude`() {
    val log = mutableListOf<String>()
    val spec = FluidSearchSpec("a", {}, onCloseClick = { log += "croce" }, onClose = { log += "motivo:$it" })
    fluidSearchCloseKey(spec) { log += "chiusa" }
    assertEquals(listOf("croce", "motivo:FluidSearchCloseReason.Cancel", "chiusa"), log)
  }
}
