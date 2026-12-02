package dev.antigravity.fluidengine.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.69 (K-07.11) · Il filtro dei dati personali ora vive in `engine-foundation` (stesso pacchetto, stesso nome): qui ci
 * sono le prove che toccano la sua parte interna e che non hanno bisogno di niente della diagnostica. Le altre prove del
 * filtro (`FluidLogAndScrubberTest`, R3, R4) restano in `engine-diagnostics` e lo raggiungono con lo stesso nome.
 */
class FluidPrivacyScrubberLuhnTest {

  @Test
  fun `il controllo di Luhn separa una carta da un numero lungo qualsiasi`() {
    assertFalse(FluidPrivacyScrubber.luhn("4111111111111112"))
    assertTrue(FluidPrivacyScrubber.luhn("4111111111111111"))
  }

  @Test
  fun `una carta vera si toglie come carta, un numero lungo che non lo e' no`() {
    assertEquals("«[carta]»", FluidPrivacyScrubber.scrub("4111 1111 1111 1111"))
    assertFalse(FluidPrivacyScrubber.scrub("4111 1111 1111 1112").contains("«[carta]»"))
  }

  @Test
  fun `il filtro funziona da solo, senza niente della diagnostica`() {
    val scrubbed = FluidPrivacyScrubber.scrub("scrivimi a mario.rossi@example.com o al +39 333 123 4567")
    assertFalse(scrubbed.contains("example.com"))
    assertTrue(scrubbed.contains("«[email]»"))
    assertTrue(scrubbed.contains("«[telefono]»"))
  }
}
