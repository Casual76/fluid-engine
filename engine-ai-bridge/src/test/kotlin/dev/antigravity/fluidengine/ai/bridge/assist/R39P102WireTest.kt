package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.testing.AiAssistTranscribeFixtures
import org.junit.Assert.*
import org.junit.Test

class R39P102WireTest {
  @Test fun leProveDelleAppUsanoIlFiloDelPonte() {
    val request = AiAssistTranscribeRequest(First, "audio/mp4")
    val audio = AiAssistTranscribeAudio("content://$NotesP7.ai.attach/j/synthetic0000003", 40)
    val caps = AiAssistTranscribeCapabilities(emptyList(), "EUR")
    val status = AiAssistTranscriptionStatus(First, "paused", "key_billing", service = "Groq")
    val wire = AiAssistTranscribeFixtures.request(request, audio)
    assertEquals(request to audio, AiAssistTranscribeWire.requestOf(NotesP7, wire))
    assertEquals(caps, AiAssistTranscribeWire.capabilitiesOf(AiAssistTranscribeFixtures.capabilities(caps)))
    assertEquals(status, AiAssistTranscribeWire.statusOf(First, AiAssistTranscribeFixtures.status(status)))
  }
}
