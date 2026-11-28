package dev.antigravity.fluidengine.diagnostics

import java.time.ZoneOffset
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidLogR4Test {
  @After
  fun tearDown() = FluidLog.clear()

  @Test
  fun lowercaseIbanIsHidden() {
    // Le cifre di controllo 00 sono volutamente errate.
    val iban = "it00x0542811${""}101000000123456"
    assertHidden("IBAN minuscolo", "Verso $iban.", iban, "Verso «[iban]».")
    val spaced = iban.chunked(4).joinToString(" ")
    assertHidden("IBAN minuscolo con spazi", "Verso $spaced.", spaced, "Verso «[iban]».")
  }

  @Test
  fun passwordIsHiddenInJson() {
    val password = """demo con ${""}spazi e \"virgolette\""""
    assertHidden(
      "password JSON con spazi e virgolette",
      """Configurazione {"password": "$password","enabled":true}""",
      password,
      """Configurazione {"password": "«[nascosto]»","enabled":true}""",
    )
  }

  @Test
  fun credentialFieldsAreHiddenInTechnicalText() {
    val value = "fn${""}7"
    for (name in listOf("apiKey", "access_token", "refresh_token", "client_secret", "api_token")) {
      assertHidden(name, "$name=$value", value, "$name=«[nascosto]»")
      assertHidden(name, """{"$name":"$value"}""", value, """{"$name":"«[nascosto]»"}""")
    }
  }

  @Test
  fun pampaRecoveryCodeIsHiddenWithOrWithoutLastHyphen() {
    val compact = "abcde-fghjk-${""}mnpqr-stuvw-23456z"
    val grouped = compact.dropLast(1) + "-" + compact.last()
    for (code in listOf(compact, grouped)) {
      assertHidden("codice di recupero", "Recupero Pampa ($code).", code, "Recupero Pampa («[codice di recupero]»).")
    }
  }

  @Test
  fun ordinaryCodeAndTokenPhrasesStayReadable() {
    for (text in listOf("Il codice è pronto", "Il token è scaduto", "Lo stato del token è attivo", "Consumati 3 token oggi")) {
      assertEquals(text, FluidPrivacyScrubber.scrub(text))
    }
  }

  private fun assertHidden(label: String, input: String, secret: String, expected: String) {
    val isolated = Regex("(?<![\\w-])" + Regex.escape(secret) + "(?![\\w-])")
    assertTrue(label, isolated.containsMatchIn(input))
    val scrubbed = FluidPrivacyScrubber.scrub(input)
    assertFalse("$label nel testo ripulito", isolated.containsMatchIn(scrubbed))
    assertEquals(label, expected, scrubbed)

    FluidLog.clear()
    FluidLog.warn("prova", input)
    val exported = FluidLog.export(zone = ZoneOffset.UTC).single()
    assertFalse("$label nel registro esportato", isolated.containsMatchIn(exported))
    assertTrue(label, exported.endsWith(expected))
  }
}
