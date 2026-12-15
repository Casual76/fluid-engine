package dev.antigravity.fluidengine.wear.components

import androidx.test.core.app.ApplicationProvider
import android.app.Application
import dev.antigravity.fluidengine.foundation.FluidLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39 · FY-71: le parole di serie dei dialoghi dell'orologio («Conferma», «Annulla», «Fatto») stanno nelle risorse del
 * modulo (`values/` inglese, `values-it/` italiano) e nella lista `FluidWearStrings.of(lingua)`, e le due devono dire la
 * stessa cosa.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39FY71StringsTest {
  private val application: Application get() = ApplicationProvider.getApplicationContext()

  @Test
  fun `l'italiano e quello del costruttore, l'inglese e english()`() {
    assertEquals(FluidWearStrings(), FluidWearStrings.of(FluidLanguage.Italian))
    assertEquals(FluidWearStrings.english(), FluidWearStrings.of(FluidLanguage.English))
    assertEquals("Conferma", FluidWearStrings().confirm)
    assertEquals("Annulla", FluidWearStrings().cancel)
    assertEquals("Fatto", FluidWearStrings().done)
    assertEquals("Confirm", FluidWearStrings.english().confirm)
    assertEquals("Cancel", FluidWearStrings.english().cancel)
    assertEquals("Done", FluidWearStrings.english().done)
  }

  @Test
  fun `nessuna parola e vuota e le due lingue differiscono`() {
    for (strings in listOf(FluidWearStrings(), FluidWearStrings.english())) {
      assertTrue(strings.confirm.isNotBlank() && strings.cancel.isNotBlank() && strings.done.isNotBlank())
    }
    assertNotEquals(FluidWearStrings(), FluidWearStrings.english())
  }

  @Test
  @Config(qualifiers = "en")
  fun `le risorse in inglese dicono quello che dice english()`() {
    assertEquals(FluidWearStrings.english(), FluidWearStrings.fromResources(application.resources))
    assertEquals("Confirm", FluidWearStrings.fromResources(application.resources).confirm)
  }

  @Test
  @Config(qualifiers = "it")
  fun `le risorse in italiano dicono quello che dice il costruttore`() {
    assertEquals(FluidWearStrings(), FluidWearStrings.fromResources(application.resources))
    assertEquals("Conferma", FluidWearStrings.fromResources(application.resources).confirm)
  }

  @Test
  @Config(qualifiers = "fr")
  fun `in una lingua che l'engine non ha ripiega sull'inglese`() {
    assertEquals(FluidWearStrings.english(), FluidWearStrings.fromResources(application.resources))
    assertEquals("Cancel", FluidWearStrings.fromResources(application.resources).cancel)
  }
}
