package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.testing.CredentialR4Samples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAssistRedactionR4Test {
  @Test fun sharedCredentialsAreRedactedInWholeTextAndAtEveryCut() {
    val leaks = mutableListOf<String>()
    for (sample in CredentialR4Samples.secrets) {
      val input = "${sample.text}, fine."
      fun verify(out: String, path: String) {
        if (sample.leaksIn(out) || AiAssistRedaction.Hidden !in out) {
          leaks += "${sample.label} ($path)"
        }
        assertTrue("${sample.label} conserva il testo attorno", out.startsWith("ricevuto") && out.endsWith("fine."))
      }
      verify(AiAssistRedaction.scrub(input), "intero")
      for (cut in 1 until input.length) {
        val stream = AiAssistRedaction.Stream()
        verify(stream.push(input.substring(0, cut)) + stream.push(input.substring(cut)) + stream.drain(), "taglio $cut")
      }
    }
    assertEquals("credenziali sfuggite (primo percorso per caso)", emptyList<String>(), leaks.distinctBy { it.substringBefore(" (") })
  }

  @Test fun ordinaryTextAndShortCodesSurviveEveryCut() {
    for (input in CredentialR4Samples.ordinary) {
      assertEquals(input, AiAssistRedaction.scrub(input))
      for (cut in 1 until input.length) {
        val stream = AiAssistRedaction.Stream()
        assertEquals("taglio $cut", input, stream.push(input.substring(0, cut)) + stream.push(input.substring(cut)) + stream.drain())
      }
    }
    val longName = "android-".repeat(12) + "task-manager-android-app"
    val longStream = AiAssistRedaction.Stream(maxHold = 32, maxKeyHold = 64)
    val early = longName.chunked(5).joinToString("") { longStream.push(it) }
    assertEquals(longName, early + longStream.drain())
    val tail = "Un token"
    val stream = AiAssistRedaction.Stream()
    assertEquals(tail, stream.push(tail) + stream.drain(complete = false))
  }

  @Test fun previewMarkerKeepsOrdinaryTextAndRecognizesAnIncompleteKey() {
    assertEquals(-1, AiAssistRedaction.firstMarker("Uso task-manager-android-app"))
    assertEquals(-1, AiAssistRedaction.firstMarker("Il token è crittograficamente firmato"))
    val preview = "Attendo gsk_${""}Z4m"
    assertEquals(preview.indexOf('g'), AiAssistRedaction.firstMarker(preview))
  }

  @Test fun naturalTokenStaysPrivateWhenItsValueIsOverTheStreamLimit() {
    val sample = CredentialR4Samples.secrets.single { it.label == "token in italiano" }
    val value = sample.value + "9z".repeat(50)
    val input = sample.text.replace(sample.value, value)
    val stream = AiAssistRedaction.Stream(maxHold = 32, maxKeyHold = 64)
    val out = input.chunked(3).joinToString("") { stream.push(it) } + stream.drain()
    assertFalse("il valore lungo ? uscito", sample.copy(value = value).leaksIn(out))
    assertFalse("la coda del valore è uscita", Regex("""(?<![A-Za-z0-9])(?:9z){8,}(?![A-Za-z0-9])""").containsMatchIn(out))
    assertTrue("lo stream conserva il testo prima della credenziale", out == "ricevuto: il " + AiAssistRedaction.Hidden)
  }
}
