package dev.antigravity.fluidengine.diagnostics

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidCredentialFieldsC4Test {
  @After fun reset() = FluidLog.clear()

  @Test fun fieldsAndHeadersAreHiddenBeforeExport() {
    val secret = "abc123${""}finta"
    for (input in listOf(
      """{"accessToken":"$secret"}""", "clientSecret=$secret", "passphrase=$secret",
      "passphrase=$secret altra parola $secret", "private_key=$secret", "privateKey=$secret", "sessionId=$secret",
      "Authorization: Basic $secret==", "Authorization: Custom $secret", "Basic $secret==",
      "Cookie: session=$secret; other=$secret",
    )) {
      assertFalse(FluidPrivacyScrubber.scrub(input).contains(secret))
      FluidLog.clear()
      FluidLog.event("rete", input)
      val export = FluidLog.export().single()
      assertFalse(export.contains(secret))
      assertTrue(export.contains("«["))
    }
    val safe = "La sessione ? pronta. Il modello ? Basic e ci sono 3 token."
    assertEquals(safe, FluidPrivacyScrubber.scrub(safe))
  }
}
