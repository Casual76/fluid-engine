package dev.antigravity.fluidengine.sample.novita

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatRecord
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscription
import dev.antigravity.fluidengine.ai.bridge.assist.testing.AiAssistHostFixtures
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class F8p122AssistFixturesTest {
  @get:Rule val folder = TemporaryFolder()

  @Test
  fun kitIsAvailableToAnExternalTestModule() = runBlocking {
    val kit = AiAssistHostFixtures { _, sink -> sink.text("Risposta di prova") }
    val caller = AiAssistCaller("dev.prova.ospite", "App di prova")
    val call = AiAssistCall("domanda-1", caller, AiAssistTask.answer("Domanda di prova"), null, AiAssistRequest.ToolsNone, "it", 1000)
    val answer = StringBuilder()
    kit.executor.execute(call, object : AiAssistSink {
      @Deprecated("Frase di stato di prova")
      override fun status(line: String, app: String?) = Unit
      override fun text(delta: String) { answer.append(delta) }
      override fun receipt(receipt: AiAssistReceipt) = Unit
    })
    assertEquals("Risposta di prova", answer.toString())
    assertEquals(listOf(call), kit.executor.calls)

    val chat = AiAssistChatRecord("chat-1", caller.packageName, ready = true, createdAtMillis = 1, text = true)
    kit.chats.put(chat)
    assertEquals(chat, kit.chats.get(chat.chatId))

    val audio = folder.newFile()
    val transcription = AiAssistTranscription("dettatura-1", caller, audio, "audio/wav", 0, "it", emptyList(), "", 1000)
    assertEquals("it", kit.transcriber.transcribe(transcription).language)
    assertEquals(listOf(transcription), kit.transcriber.calls)
    val receipt = AiAssistDictationReceipt("dettatura-1", 1, accepted = true, finished = true)
    kit.receipts.put(receipt)
    assertEquals(receipt, kit.receipts.get(receipt.key))
  }
}
