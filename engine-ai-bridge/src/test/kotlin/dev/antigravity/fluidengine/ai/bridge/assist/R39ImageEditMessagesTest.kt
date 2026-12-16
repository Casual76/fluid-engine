package dev.antigravity.fluidengine.ai.bridge.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    assertEquals("Aria non ha risposto in tempo", AiAssistTexts.message(AiAssistError(AiAssistError.Timeout), "it"))
  }
}
