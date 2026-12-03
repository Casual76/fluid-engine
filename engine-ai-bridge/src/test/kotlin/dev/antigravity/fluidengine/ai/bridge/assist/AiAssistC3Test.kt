package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R5 · C3 · W3 Sol 5: Aria legge il meteo per due localita' di fila. Il ponte manda due eventi numerati, ma l'app li
 * mostrava come una riga sola della sequenza aperta («Leggo il meteo» una volta), perche' `AiStatusStep.append` scartava
 * il secondo passo uguale al primo. I reinvii si scartano dal numero dell'evento (`seq`); due azioni con eventi diversi
 * restano due righe. La riga scritta a mano della strada di prima (`status`, deprecata) che si ripete uguale resta una.
 */
class AiAssistC3Test {

  @Test fun `due letture del meteo di fila sono due righe della sequenza`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      sink.tool("meteo_previsioni", "dev.pampa.fluidweather")
      delay(60)
      sink.tool("meteo_previsioni", "dev.pampa.fluidweather")
      delay(60)
      sink.text("Fatto. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    assertEquals(listOf("Leggo il meteo", "Leggo il meteo"), listener.progress().steps.map { it.line })
  }

  @Test fun `anche nello stesso istante, prima di un invio, le due azioni restano due`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      sink.tool("meteo_previsioni", "dev.pampa.fluidweather")
      sink.tool("meteo_previsioni", "dev.pampa.fluidweather")
      delay(60)
      sink.text("Fatto. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    assertEquals(2, listener.progress().steps.count { it.line == "Leggo il meteo" })
  }

  @Suppress("DEPRECATION")
  @Test fun `la riga scritta a mano ripetuta uguale resta una riga sola`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      sink.status("Controllo il meteo", "dev.pampa.fluidweather")
      delay(60)
      sink.status("Controllo il meteo", "dev.pampa.fluidweather")
      delay(60)
      sink.text("Fatto. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    assertEquals(listOf("Leggo il meteo"), listener.progress().steps.map { it.line })
  }

  @Test fun `un evento rimandato col suo numero non si ripete`() {
    val first = AiAssistWireEvent(1L, AiAssistProtocol.TYPE_STATUS, line = "Leggo il meteo", app = "dev.pampa.fluidweather", kind = AiStatusPhrases.KindTool, icon = "weather")
    val second = first.copy(seq = 2L)
    val assembler = AiAssistAssembler(clock = { 0L })
    assembler.add(listOf(first, second))
    assembler.add(listOf(second, first))
    assertEquals(2, assembler.progress.steps.size)
  }
}
