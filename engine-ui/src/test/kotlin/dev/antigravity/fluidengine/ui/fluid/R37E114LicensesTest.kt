package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.lazy.LazyListScope
import java.lang.reflect.Modifier as JvmModifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · E-114 (Pampa Archive) · Piu' sezioni di licenze nella stessa lista e il link ai sorgenti.
 *
 * - `fluidLicensesSection(key = …)`: le tre voci della sezione (intestazione, corpo, nota) hanno chiavi che cominciano
 *   con [key]. Di serie [key] lascia le chiavi di sempre (`fluid-licences-header`, `-body`, `-footnote`); due sezioni con
 *   chiavi uguali nella stessa `LazyColumn` cadono (Compose non accetta chiavi doppie), con chiavi diverse no.
 * - `FluidLicense.sourceUrl` (facoltativo): il link «Sorgenti», con la sua parola in `FluidLabels.licensesSources`.
 * - Le firme di prima restano, al sorgente e sul JVM.
 *
 * Le prove nella `LazyColumn` vera (nessuna caduta, il link che si vede e che apre) sono in `:sample`
 * (`R37E114LicensesUiTest`).
 */
class R37E114LicensesTest {

  // --- Le chiavi ---------------------------------------------------------------------------------------------------

  @Test fun `di serie le chiavi sono quelle di sempre`() {
    assertEquals(
      listOf("fluid-licences-header", "fluid-licences-body", "fluid-licences-footnote"),
      fluidLicensesItemKeys(),
    )
    assertEquals(fluidLicensesItemKeys(), fluidLicensesItemKeys("fluid-licences"))
  }

  @Test fun `due sezioni con chiavi diverse non hanno nessuna chiave in comune`() {
    val a = fluidLicensesItemKeys("archive-gpl3")
    val b = fluidLicensesItemKeys("archive-gpl2")
    assertEquals(3, a.toSet().size)
    assertEquals(3, b.toSet().size)
    assertTrue("chiavi doppie: ${a.intersect(b.toSet())}", a.intersect(b.toSet()).isEmpty())
    // E con quella di serie, la sezione dell'engine a fianco di una dell'app.
    assertTrue(a.intersect(fluidLicensesItemKeys().toSet()).isEmpty())
    assertTrue(b.intersect(fluidLicensesItemKeys().toSet()).isEmpty())
  }

  @Test fun `la stessa chiave dà le stesse voci, che e' il motivo per cui il parametro c'e'`() {
    assertEquals(fluidLicensesItemKeys("x"), fluidLicensesItemKeys("x"))
    assertNotEquals(fluidLicensesItemKeys("x"), fluidLicensesItemKeys("y"))
  }

  @Test fun `le chiavi di una sezione sono tutte diverse fra loro`() {
    for (key in listOf("fluid-licences", "a", "archive-programmi", "")) {
      val keys = fluidLicensesItemKeys(key)
      assertEquals("chiavi doppie dentro la sezione `$key`: $keys", keys.size, keys.toSet().size)
    }
  }

  // --- I dati ------------------------------------------------------------------------------------------------------

  @Test fun `sourceUrl e' facoltativo e di serie null, le chiamate di prima compilano`() {
    val plain = FluidLicense("Programma", "Autore", "GPL-3.0", "https://example.org/p", "Fa una cosa.")
    assertNull(plain.sourceUrl)
    val named = FluidLicense(name = "Programma", author = "Autore", licence = "GPL-3.0", url = "https://example.org/p", role = "Fa una cosa.")
    assertEquals(plain, named)
    val withSource = FluidLicense("Programma", "Autore", "GPL-2.0-only", "https://example.org/l", "Fa una cosa.", "https://example.org/src")
    assertEquals("https://example.org/src", withSource.sourceUrl)
    assertNotEquals(plain, withSource)
    assertEquals(withSource, plain.copy(licence = "GPL-2.0-only", url = "https://example.org/l", sourceUrl = "https://example.org/src"))
    assertNull(withSource.copy(sourceUrl = null).sourceUrl)
    assertEquals("https://example.org/src", withSource.copy(name = "Altro").sourceUrl)
  }

  @Test fun `le licenze dell'engine non hanno sorgenti da dire`() {
    assertTrue(FluidEngineLicenses.all { it.sourceUrl == null })
  }

  // --- Le parole ---------------------------------------------------------------------------------------------------

  @Test fun `la parola del link e' nei testi dell'engine, in italiano e in inglese`() {
    assertEquals("Sorgenti", FluidLabels().licensesSources)
    assertEquals("Source code", FluidLabels.english().licensesSources)
    assertNotEquals(FluidLabels().licensesSources, FluidLabels.english().licensesSources)
    assertEquals("Codice", FluidLabels().copy(licensesSources = "Codice").licensesSources)
  }

  // --- Le firme di prima --------------------------------------------------------------------------------------------

  private val cls = FluidLicense::class.java
  private val string = String::class.java
  private val five = Array<Class<*>>(5) { string }

  @Test fun `il costruttore a cinque campi di prima c'e' ancora sul JVM`() {
    val constructor = cls.getDeclaredConstructor(*five)
    assertTrue(JvmModifier.isPublic(constructor.modifiers))
    val made = constructor.newInstance("Nome", "Autore", "MIT", "https://example.org", "Ruolo")
    assertEquals("Nome", made.name)
    assertEquals("Ruolo", made.role)
    assertNull(made.sourceUrl)
    assertNotNull(cls.getDeclaredConstructor(*five, string))
  }

  @Test fun `copy e componentN di prima restano, il sesto e' sourceUrl`() {
    val copy = cls.getDeclaredMethod("copy", *five)
    val copied = copy.invoke(FluidLicense("A", "B", "C", "D", "E", "F"), "A2", "B", "C", "D", "E") as FluidLicense
    assertEquals("A2", copied.name)
    assertEquals("F", copied.sourceUrl)
    assertNotNull(cls.getDeclaredMethod("copy\$default", cls, *five, Int::class.javaPrimitiveType, Any::class.java))
    for (i in 1..6) assertEquals(string, cls.getDeclaredMethod("component$i").returnType)
  }

  @Test fun `fluidLicensesSection di prima c'e' ancora sul JVM, con il suo ponte`() {
    val file = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidLicensesKt")
    val old = arrayOf<Class<*>>(LazyListScope::class.java, string, string, List::class.java, Boolean::class.javaPrimitiveType!!)
    assertNotNull(file.getDeclaredMethod("fluidLicensesSection", *old))
    assertNotNull(file.getDeclaredMethod("fluidLicensesSection\$default", *old, Int::class.javaPrimitiveType, Any::class.java))
    // E quella con la chiave, in coda.
    assertNotNull(file.getDeclaredMethod("fluidLicensesSection", *old, string))
  }
}
