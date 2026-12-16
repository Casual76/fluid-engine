package dev.antigravity.fluidengine.ai.bridge.assist

import org.junit.Assert.assertFalse
import org.junit.Test

class R39ImageEditStartedTest {
  @Test fun ilRegistroNonMostraNemmenoIlPrefissoDelLavoro() {
    val event = AiAssistImageEditStarted("risultato", "foto", "ABCDEF0123456789abcdef", "istruzione privata")
    val text = event.toString()
    assertFalse(text.contains(event.opId.take(6)))
    assertFalse(text.contains(event.instruction))
  }
}
