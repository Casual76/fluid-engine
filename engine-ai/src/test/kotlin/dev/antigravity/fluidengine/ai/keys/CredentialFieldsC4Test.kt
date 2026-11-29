package dev.antigravity.fluidengine.ai.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CredentialFieldsC4Test {
  @Test fun structuredFieldsAreHiddenInTextAndAcrossChunks() {
    val secret = "abc123${""}finta"
    val words = "demo con ${""}spazi"
    val inputs = listOf(
      """"accessToken": "$secret"""",
      "clientSecret=$secret",
      """passphrase="$words"""",
      "passphrase=$words",
      "private_key=$secret",
      "privateKey=$secret",
      "sessionId=$secret",
      "Authorization: Basic $secret==",
      "Authorization: Custom $secret",
      "Basic $secret==",
      "Cookie: session=$secret; other=$secret",
    )
    for (input in inputs) {
      assertTrue(input.substringBefore(secret), AiCredentialText.contains(input))
      val stream = AiCredentialText.Stream("[nascosto]")
      val output = input.map { stream.push(it.toString()) }.joinToString("") + stream.drain()
      for (scrubbed in listOf(AiCredentialText.scrub(input, "[nascosto]"), output)) {
        assertFalse(scrubbed.contains(secret))
        assertFalse(scrubbed.contains(words))
        assertTrue(scrubbed.contains("[nascosto]"))
      }
    }
    val safe = "La sessione ? pronta. Il modello ? Basic e ci sono 3 token."
    assertEquals(safe, AiCredentialText.scrub(safe, "[nascosto]"))
  }
}
