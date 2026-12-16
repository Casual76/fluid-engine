package dev.antigravity.fluidengine.ai.bridge.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class R39ImageEditMessagesTest {
  @Test fun ilRifiutoPrimaDellaReteDistingueLaMancataPartenza() {
    val error = AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonNotSent)
    assertEquals("Non è partito niente", AiAssistTexts.message(error, "it"))
    assertEquals("Nothing was sent", AiAssistTexts.message(error, "en"))
  }

  @Test fun unaConsegnaTardivaNonInvitaAInviareDiNuovo() {
    val error = AiAssistError(AiAssistError.Timeout, reason = AiAssistImageEdit.ReasonDeliveryTimeout)
    assertEquals("La foto potrebbe arrivare fra poco", AiAssistTexts.message(error, "it"))
    assertEquals("The photo may arrive shortly", AiAssistTexts.message(error, "en"))
    assertNull(AiAssistImageEdit.actionFor(error))
    // R39-AB: chi guarda solo retryable non la fa pagare due volte.
    assertFalse(error.retryable)
    assertTrue(AiAssistError(AiAssistError.Timeout).retryable)
    assertEquals("Aria non ha risposto in tempo", AiAssistTexts.message(AiAssistError(AiAssistError.Timeout), "it"))
  }
}
