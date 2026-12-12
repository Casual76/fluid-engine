package dev.antigravity.fluidengine.ai.bridge.assist

import org.junit.Assert.*
import org.junit.Test

class R38P36aTranscribeTest {
  @Test fun soloNotesConAccordoEsplicito() {
    assertFalse("transcribe" in AiAssistPolicy.AllScopes)
    assertEquals(setOf("dev.pampa.pampanotes"), AiAssistPolicy.DEFAULT.filterValues { "transcribe" in it.scopes }.keys)
    val feature = AiAssistFeatures.Known.single { it.capability == "assist_transcribe" }
    assertEquals(setOf(1), feature.knownVersions)
    assertEquals("transcribe", feature.block)
    assertFalse(AiAssistProtocol.negotiationRequest(emptyList()).toString().contains(feature.capability))
  }

  @Test fun venticinqueMinutiSenzaSovrapposizioni() {
    val times = AiAssistTranscribe.cuts(1_500_000, listOf(570_000L, 590_000L, 1_200_000L))
    assertEquals(listOf(0L, 590_000L, 1_200_000L, 1_500_000L), times)
    assertTrue(times.zipWithNext().all { (a,b) -> b - a >= 60_000L })
  }

  @Test fun nessunPermessoImplicitoPerLeSpese() {
    assertEquals("stop", AiAssistTranscribeBudget().onUnknownCharge)
    assertEquals("pampai", AiAssistTranscribeUi(choices = "app").answerIn)
    assertEquals("app", AiAssistTranscribeUi("app", true).answerIn)
    for (code in listOf("price_confirm","key_billing","words_quota","uncertain_spend","waiting_quota","charge_unresolved","uri_lost","expired")) {
      assertNotEquals(AiAssistTexts.transcription(code, "it"), AiAssistTexts.transcription(code, "en"))
    }
    assertTrue(AiAssistTexts.transcription("uncertain_spend", "it").contains("due volte"))
    assertTrue(AiAssistTexts.transcription("price_confirm", "en").contains("no limit"))
  }

  @Test fun ilParserControllaVersioneTempiEImpronta() {
    val id = AiAssistDictation.newOpId()
    val result = AiAssistTranscriptionResult(id, true, 200, "it", "requested", listOf(
      AiAssistTranscriptionChunk(0, 0, 100, "done", timing = "word", text = "uno"),
      AiAssistTranscriptionChunk(1, 100, 200, "done", timing = "segment", text = "due"),
    ), listOf(AiAssistTimedSegment(0, 100, "uno", listOf(AiAssistTimedWord("uno", 0, 100))),
      AiAssistTimedSegment(100, 200, "due", chunk = 1)))
    val body = result.json()
    val parsed = AiAssistTranscriptionResult.parse(body)
    assertFalse(parsed.languageDetected)
    assertEquals("segment", parsed.timing)
    assertTrue(parsed.segments.last().words.isEmpty())
    for (bad in listOf(body.replace("\"version\":1", "\"version\":2"), body.replace("\"startMillis\":0", "\"startMillis\":101"))) {
      assertThrows(AiAssistException::class.java) { AiAssistTranscriptionResult.parse(bad) }
    }
    val ref = AiAssistResultRef(id, "content://dev.pampa.pampai.ai.result/r/$id", "transcript", "application/json",
      body.toByteArray().size.toLong(), "0".repeat(64), 1000)
    val target = java.io.File.createTempFile("p7-", ".json")
    try {
      assertEquals("file_changed", AiAssistResultCopy.copyTo(ref, body.byteInputStream(), target)?.code)
      assertEquals(0L, target.length())
    } finally { target.delete() }
  }

  @Test fun firmePrecedentiDelClienteEDelloStato() {
    assertNotNull(AiAssistClient::class.java.getConstructor(android.content.Context::class.java, AiAssistClientConfig::class.java))
    assertTrue(AiAssistClient::class.java.methods.any { it.name == "dictate" && it.parameterTypes.first() == AiAssistDictationRequest::class.java })
    assertTrue(AiAssistStatus::class.java.declaredMethods.any { it.name == "copy" && it.parameterCount == 14 })
    assertTrue(AiAssistStatus::class.java.declaredMethods.any { it.name == "component14" })
  }
}
