package dev.antigravity.fluidengine.ai.tools

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R5 · C3 · W3 Sol 5: due azioni con la stessa frase («Leggo il meteo» per due localita' di fila, con la stessa app)
 * diventavano una riga sola della sequenza aperta, perche' [AiStatusStep.append] scartava un passo uguale all'ultimo. I
 * reinvii li scarta gia' chi conosce il numero dell'evento (l'assemblatore di `engine-ai-bridge`, sul `seq`): qui uno
 * strumento e' sempre un'azione in piu'. Un ragionamento che si ripete resta invece un passo solo.
 */
class AiStatusStepC3Test {
  private val meteo = AiStatusStep(AiStatusPhrases.KindTool, "Leggo il meteo", app = "dev.pampa.fluidweather", icon = "weather")

  @Test fun `due azioni con la stessa frase restano due passi`() {
    val steps = AiStatusStep.append(AiStatusStep.append(emptyList(), meteo), meteo)
    assertEquals(listOf(meteo, meteo), steps)
  }

  @Test fun `un ragionamento che si ripete resta un passo solo, col suo riassunto`() {
    val think = AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(0), icon = AiStatusPhrases.IconThinking)
    val withSummary = think.copy(title = "Capisco", text = "Il voto pesa")
    var steps = AiStatusStep.append(emptyList(), withSummary)
    steps = AiStatusStep.append(steps, think)
    steps = AiStatusStep.append(steps, think)
    assertEquals(listOf(withSummary), steps)
  }
}
