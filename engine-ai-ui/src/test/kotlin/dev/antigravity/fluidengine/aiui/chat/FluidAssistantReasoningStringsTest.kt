package dev.antigravity.fluidengine.aiui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R4 · scelte di Alessio del 28/11/2026: a lavoro finito l'intestazione del ragionamento dice «Ci ho lavorato 8 s», Aria
 * che parla in prima persona (prima «Elaborato per 8 s»). La stessa frase la legge TalkBack. L'inglese resta «Worked for».
 */
class FluidAssistantReasoningStringsTest {

  @Test
  fun `a lavoro finito dice Ci ho lavorato, coi secondi, i minuti e le ore`() {
    val strings = FluidAssistantReasoningStrings()
    assertEquals("Ci ho lavorato 8 s", strings.workedFor(7_100))
    assertEquals("Ci ho lavorato 1 min 5 s", strings.workedFor(65_000))
    assertEquals("Ci ho lavorato 22 min 10 s", strings.workedFor(1_330_000))
    assertEquals("Ci ho lavorato 1 h 3 min", strings.workedFor(3_780_000))
    assertEquals("Ci ho lavorato meno di un secondo", strings.workedFor(400))
  }

  @Test
  fun `in inglese resta Worked for`() {
    assertEquals("Worked for 8s", FluidAssistantReasoningStrings.english().workedFor(7_100))
    assertEquals("Worked for 1m 5s", FluidAssistantReasoningStrings.english().workedFor(65_000))
  }
}
