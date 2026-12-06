package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatFileDraft
import dev.antigravity.fluidengine.account.chat.ChatFileKind
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatJson
import dev.antigravity.fluidengine.account.chat.ChatMessageBody
import dev.antigravity.fluidengine.account.chat.ChatQuote
import dev.antigravity.fluidengine.account.chat.ChatReceivedQuote
import dev.antigravity.fluidengine.account.chat.ChatRefusal
import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.valueOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FintoCitazioniTest {
  @Test
  fun ricevuteConESenzaAutorePassanoDaRitiroESchema() = runBlocking {
    val h = FakeChatHarness()
    h.scene.signIn()
    h.scene.grant()
    assertTrue(h.chats.hello() is ChatResult.Ok)
    val pid = h.scene.addContact("Ada")
    val cid = h.scene.addGroup("Gruppo", listOf(pid))
    val withoutAuthor = ChatReceivedQuote.WithoutAuthor(ProvaMail.newMid())
    val withAuthor = ChatQuote(ProvaMail.newMid(), pid)
    val textMid = h.store.incoming(cid, pid, "x", re = withoutAuthor)
    val fileMid = h.store.incomingFile(cid, pid, "test.txt", "text/plain", byteArrayOf(1), re = withoutAuthor)
    val knownMid = h.scene.incoming(cid, pid, "x", re = withAuthor)

    val page = h.chats.pull().valueOrNull()!!
    val messages = page.items.filterIsInstance<ChatItem.Message>()
    assertEquals(listOf(textMid, fileMid, knownMid), messages.map { it.mid })
    assertEquals(withoutAuthor, (messages[0].body as ChatMessageBody.Text).re)
    assertEquals(withoutAuthor, (messages[1].body as ChatMessageBody.File).re)
    assertEquals(withAuthor, (messages[2].body as ChatMessageBody.Text).re)
    assertEquals(emptyList<String>(), h.violations())
  }

  @Test
  fun preparaFileRifiutaUnaCitazioneSenzaAutore() = runBlocking {
    val h = FakeChatHarness()
    h.scene.signIn()
    h.scene.grant()
    assertTrue(h.chats.hello() is ChatResult.Ok)
    val pid = h.scene.addContact("Ada")
    val draft = ChatFileDraft(
      h.scene.cidOf(pid), ProvaMail.newMid(), ChatFileKind.FILE, "test.txt", "text/plain", 1,
      re = ChatQuote(ProvaMail.newMid(), pid),
    )
    val request = ChatJson.fileDraftRequest(draft)
    val quote = request["re"] as JsonObject
    val withoutAuthor = JsonObject(request + ("re" to JsonObject(quote - "from")))
    val result = h.chats.raw(ChatWire.FILE_PREPARE, withoutAuthor)
    assertEquals(ChatRefusal.BAD_REQUEST, (result as ChatResult.Refused).reason)
    assertTrue(h.chats.prepareFile(draft) is ChatResult.Ok)
  }
}
