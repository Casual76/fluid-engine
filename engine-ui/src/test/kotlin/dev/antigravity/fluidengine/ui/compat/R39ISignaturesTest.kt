package dev.antigravity.fluidengine.ui.compat

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.ui.fluid.FluidLicense
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferAppAction
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferFailureAction
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier as JvmModifier

/**
 * Le chiamate di prima, per il compilatore: la lambda finale è `onOpen` (non `waitingAction`), per posizione e per nome. Se
 * un parametro nuovo in coda a `FluidTransfersPage` se la prendesse, questo file non compilerebbe.
 */
@Composable
internal fun TransferCallsAsBeforeR39(items: List<FluidTransferItem>, controls: FluidTransferControls, log: MutableList<String>) {
  FluidTransfersPage(items, controls) { log += it.id }
  FluidTransfersPage(items, controls, openFailed = true) { log += it.id }
  FluidTransfersPage(items, controls, failureAction = { null }) { log += it.id }
  FluidTransfersPage(items, controls, { null }, true, Modifier, null, "Titolo") { log += it.id }
  FluidTransfersPage(items, controls, onOpen = { log += it.id })
  // La pagina con `waitingAction`: per nome, con o senza `failureAction`, e con la lambda finale di sempre.
  FluidTransfersPage(items, controls, waitingAction = { null }) { log += it.id }
  FluidTransfersPage(items, controls, waitingAction = { null }, failureAction = { null }, openFailed = true) { log += it.id }
}

/**
 * R39 · R39-I · Le firme di prima restano sul JVM e al sorgente.
 *
 * - E-153: `FluidLicense` ha `maven` come ultimo campo. Il costruttore a cinque campi (R36), quello a sei con `sourceUrl`
 *   (R37, anche il suo ponte dei valori di serie), le due `copy` di prima (con il loro `copy$default`) e i `componentN` da 1 a 6
 *   restano dove erano; il settimo è `maven`.
 * - E-152: `fluidLicensesSection`, `FluidLicenseGroup` e `FluidLicenseDetails` hanno `onOpenFailed` in coda; le firme della R36
 *   e della R37 restano sul JVM (con il ponte, per i binari già compilati).
 * - E-143: `FluidTransfersPage` ha `waitingAction` in coda; l'altra firma (a otto parametri) resta sul JVM.
 *
 * Le prove in scena (la riga che apre, l'avviso, il tasto dell'app) sono in `:sample` (`R39E152…`, `R39E143…`).
 */
class R39ISignaturesTest {

  private val string = String::class.java
  private val int = Int::class.javaPrimitiveType!!
  private val bool = Boolean::class.javaPrimitiveType!!
  private val any = Any::class.java
  private val function1 = Function1::class.java
  private val function0 = Function0::class.java
  private val license = FluidLicense::class.java
  private val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")

  private fun strings(count: Int): Array<Class<*>> = Array(count) { string }

  // --- E-153: FluidLicense ---------------------------------------------------------------------------------------

  @Test fun `maven e' facoltativo e di serie null, le chiamate di prima compilano`() {
    val plain = FluidLicense("Programma", "Autore", "MIT", "https://example.org/p", "Fa una cosa.")
    assertNull(plain.maven)
    assertNull(plain.sourceUrl)
    val withSource = FluidLicense("Programma", "Autore", "MIT", "https://example.org/p", "Fa una cosa.", "https://example.org/src")
    assertNull(withSource.maven)
    assertEquals("https://example.org/src", withSource.sourceUrl)
    val withMaven = FluidLicense("Programma", "Autore", "MIT", "https://example.org/p", "Fa una cosa.", maven = "org.example:programma")
    assertEquals("org.example:programma", withMaven.maven)
    assertNull(withMaven.sourceUrl)
    assertNotEquals(plain, withMaven)
    assertEquals(withMaven, plain.copy(maven = "org.example:programma"))
  }

  @Test fun `copy tiene maven e sourceUrl, anche quando non li nomina`() {
    val full = FluidLicense("A", "B", "C", "D", "E", "https://example.org/src", "g:n")
    assertEquals("g:n", full.copy(name = "A2").maven)
    assertEquals("https://example.org/src", full.copy(name = "A2").sourceUrl)
    assertNull(full.copy(maven = null).maven)
    assertEquals("https://example.org/src", full.copy(maven = null).sourceUrl)
    assertNull(full.copy(sourceUrl = null).sourceUrl)
    assertEquals("g:n", full.copy(sourceUrl = null).maven)
  }

  @Test fun `componentN da 1 a 6 sono quelli di prima e il settimo e' maven`() {
    val full = FluidLicense("A", "B", "C", "D", "E", "F", "G:H")
    val (name, author, licence, url, role, sourceUrl, maven) = full
    assertEquals(listOf("A", "B", "C", "D", "E"), listOf(name, author, licence, url, role))
    assertEquals("F", sourceUrl)
    assertEquals("G:H", maven)
    for (i in 1..7) assertEquals(string, license.getDeclaredMethod("component$i").returnType)
  }

  @Test fun `i costruttori di prima ci sono ancora sul JVM, con i loro valori di serie`() {
    val five = license.getDeclaredConstructor(*strings(5))
    assertTrue(JvmModifier.isPublic(five.modifiers))
    val madeFive = five.newInstance("N", "A", "L", "U", "R")
    assertNull(madeFive.sourceUrl)
    assertNull(madeFive.maven)

    val six = license.getDeclaredConstructor(*strings(6))
    assertTrue(JvmModifier.isPublic(six.modifiers))
    val madeSix = six.newInstance("N", "A", "L", "U", "R", "S")
    assertEquals("S", madeSix.sourceUrl)
    assertNull(madeSix.maven)

    // Il ponte dei valori di serie della R37 (`sourceUrl = null`): un binario che omette l'ultimo argomento lo chiama così.
    val sixBridge = license.getDeclaredConstructor(*strings(6), int, marker)
    val omitted = sixBridge.newInstance("N", "A", "L", "U", "R", null, 0b100000, null)
    assertNull(omitted.sourceUrl)
    assertNull(omitted.maven)

    val seven = license.getDeclaredConstructor(*strings(7))
    assertTrue(JvmModifier.isPublic(seven.modifiers))
    assertEquals("M", seven.newInstance("N", "A", "L", "U", "R", "S", "M").maven)
    assertNotNull(license.getDeclaredConstructor(*strings(7), int, marker))
  }

  @Test fun `le copy di prima ci sono ancora sul JVM, con il loro copy default`() {
    val start = FluidLicense("A", "B", "C", "D", "E", "S", "M")
    val five = license.getDeclaredMethod("copy", *strings(5))
    assertEquals(license, five.returnType)
    val copiedFive = five.invoke(start, "A2", "B", "C", "D", "E") as FluidLicense
    assertEquals("A2", copiedFive.name)
    assertEquals("S", copiedFive.sourceUrl)
    assertEquals("M", copiedFive.maven)
    assertNotNull(license.getDeclaredMethod("copy\$default", license, *strings(5), int, any))

    val six = license.getDeclaredMethod("copy", *strings(6))
    val copiedSix = six.invoke(start, "A", "B", "C", "D", "E", "S2") as FluidLicense
    assertEquals("S2", copiedSix.sourceUrl)
    assertEquals("M", copiedSix.maven)
    assertNotNull(license.getDeclaredMethod("copy\$default", license, *strings(6), int, any))

    val seven = license.getDeclaredMethod("copy", *strings(7))
    assertEquals("M2", (seven.invoke(start, "A", "B", "C", "D", "E", "S", "M2") as FluidLicense).maven)
    assertNotNull(license.getDeclaredMethod("copy\$default", license, *strings(7), int, any))
  }

  @Test fun `mavenCoordinates separa le coordinate, toglie gli spazi e i vuoti`() {
    val base = FluidLicense("A", "B", "C", "D", "E")
    assertEquals(emptyList<String>(), base.mavenCoordinates)
    assertEquals(emptyList<String>(), base.copy(maven = "").mavenCoordinates)
    assertEquals(emptyList<String>(), base.copy(maven = " , ").mavenCoordinates)
    assertEquals(listOf("com.google.zxing:core"), base.copy(maven = "com.google.zxing:core").mavenCoordinates)
    assertEquals(
      listOf("androidx.camera:camera-core", "androidx.camera:camera-view"),
      base.copy(maven = "androidx.camera:camera-core,  androidx.camera:camera-view ,").mavenCoordinates,
    )
  }

  // --- E-152: le firme di fluidLicensesSection, FluidLicenseGroup e FluidLicenseDetails ------------------------------------

  private val licencesFile: Class<*> = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidLicensesKt")
  private val section = arrayOf<Class<*>>(LazyListScope::class.java, string, string, List::class.java, bool)

  @Test fun `fluidLicensesSection della R36 e della R37 ci sono ancora, con il loro ponte`() {
    // R36: senza `key`.
    assertNotNull(licencesFile.getDeclaredMethod("fluidLicensesSection", *section))
    assertNotNull(licencesFile.getDeclaredMethod("fluidLicensesSection\$default", *section, int, any))
    // R37: con la chiave, senza `onOpenFailed`.
    assertNotNull(licencesFile.getDeclaredMethod("fluidLicensesSection", *section, string))
    assertNotNull(licencesFile.getDeclaredMethod("fluidLicensesSection\$default", *section, string, int, any))
    // R39: con `onOpenFailed` in coda.
    assertNotNull(licencesFile.getDeclaredMethod("fluidLicensesSection", *section, string, function1))
    assertNotNull(licencesFile.getDeclaredMethod("fluidLicensesSection\$default", *section, string, function1, int, any))
  }

  @Test fun `FluidLicenseGroup e FluidLicenseDetails di prima ci sono ancora sul JVM`() {
    val composer = Composer::class.java
    // Prima: (licences, modifier, glass) + il compositore e le due maschere.
    assertNotNull(licencesFile.getDeclaredMethod("FluidLicenseGroup", List::class.java, Modifier::class.java, bool, composer, int, int))
    // Ora: `onOpenFailed` fra `glass` e il compositore.
    assertNotNull(
      licencesFile.getDeclaredMethod("FluidLicenseGroup", List::class.java, Modifier::class.java, bool, function1, composer, int, int),
    )
    assertNotNull(licencesFile.getDeclaredMethod("FluidLicenseDetails", List::class.java, Modifier::class.java, composer, int, int))
    assertNotNull(
      licencesFile.getDeclaredMethod("FluidLicenseDetails", List::class.java, Modifier::class.java, function1, composer, int, int),
    )
  }

  // --- E-143: FluidTransfersPage ---------------------------------------------------------------------------------------

  @Test fun `FluidTransfersPage, le tre firme di prima non cambiano e quella con waitingAction e' una in piu`() {
    val page = Class.forName("dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPageKt")
    val composer = Composer::class.java
    val items = List::class.java
    val controls = FluidTransferControls::class.java
    val modifier = Modifier::class.java
    // A otto parametri (con `failureAction`), a sette (con `openFailed`) e a sei: come prima, al sorgente e sul JVM.
    val eight = arrayOf<Class<*>>(items, controls, function1, bool, modifier, function0, string, function1)
    val seven = arrayOf<Class<*>>(items, controls, bool, modifier, function0, string, function1)
    val six = arrayOf<Class<*>>(items, controls, modifier, function0, string, function1)
    for (old in listOf(eight, seven, six)) {
      assertNotNull(page.getDeclaredMethod("FluidTransfersPage", *old, composer, int, int))
    }
    // La nuova: `waitingAction` (terzo, senza valore di serie) e poi gli altri come nella pagina con `failureAction`.
    val withWaiting = arrayOf<Class<*>>(items, controls, function1, function1, bool, modifier, function0, string, function1)
    assertNotNull(page.getDeclaredMethod("FluidTransfersPage", *withWaiting, composer, int, int))
    // Nessuna delle tre di prima e' nascosta: chi la chiama dal sorgente (anche con la lambda finale) la trova ancora.
    for (method in page.declaredMethods.filter { it.name == "FluidTransfersPage" && !it.isSynthetic }) {
      assertTrue(method.toString(), JvmModifier.isPublic(method.modifiers))
    }
  }

  @Test fun `FluidTransferAppAction e' lo stesso tipo di FluidTransferFailureAction`() {
    val action: FluidTransferAppAction = FluidTransferFailureAction("Scarica") {}
    val same: FluidTransferFailureAction = action
    assertSame(action, same)
    assertEquals("Scarica", action.label)
    assertEquals(FluidTransferFailureAction::class.java, FluidTransferAppAction::class.java)
    // Il resolver `(FluidTransferItem) -> FluidTransferFailureAction?` e quello `(FluidTransferItem) -> FluidTransferAppAction?`
    // sono la stessa funzione: l'app può passare l'uno dove l'altro è atteso.
    val resolver: (FluidTransferItem) -> FluidTransferFailureAction? = { null }
    val asApp: (FluidTransferItem) -> FluidTransferAppAction? = resolver
    assertSame(resolver, asApp)
  }
}
