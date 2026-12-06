package dev.antigravity.fluidengine.account.chat

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatJsonQuoteTest {
  @Test
  fun textWithQuoteWithoutAuthorRemainsAMessage() {
    val message = ChatJson.item(message(textBody(quote()))) as ChatItem.Message
    val re = (message.body as ChatMessageBody.Text).re!!
    assertEquals("reply", message.mid)
    assertEquals("sender", message.from)
    assertEquals("quoted", re.mid)
    assertNull(re.from)
  }

  @Test
  fun fileWithQuoteWithoutAuthorRemainsAMessage() {
    val body = buildJsonObject {
      put("t", ChatWire.Body.FILE)
      put("k", "file")
      put("name", "test.txt")
      put("mime", "text/plain")
      put("size", 1)
      put("sha", "test-digest")
      put("re", quote())
    }
    val message = ChatJson.item(message(body)) as ChatItem.Message
    val file = message.body as ChatMessageBody.File
    assertEquals("test.txt", file.name)
    val re = file.re!!
    assertEquals("quoted", re.mid)
    assertNull(re.from)
  }

  @Test
  fun fullQuoteAndNoQuoteRemainDistinct() {
    val quoted = ChatJson.item(message(textBody(quote("quoted-author")))) as ChatItem.Message
    val unquoted = ChatJson.item(message(textBody())) as ChatItem.Message
    assertEquals("quoted-author", (quoted.body as ChatMessageBody.Text).re!!.from)
    assertNull((unquoted.body as ChatMessageBody.Text).re)
  }

  @Test
  fun quoteStillRequiresMidAndAStringAuthorWhenPresent() {
    val badQuotes = listOf(
      buildJsonObject { put("from", "quoted-author") },
      buildJsonObject { put("mid", "quoted"); put("from", 12) },
      buildJsonObject { put("mid", "quoted"); put("from", JsonNull) },
    )
    for (re in badQuotes) {
      assertTrue(ChatJson.item(message(textBody(re))) is ChatItem.Unrecognized)
    }
    assertTrue(ChatJson.item(JsonObject(message(textBody()) - "from")) is ChatItem.Unrecognized)
  }

  private fun quote(from: String? = null) = buildJsonObject {
    put("mid", "quoted")
    from?.let { put("from", it) }
  }

  private fun textBody(re: JsonObject? = null) = buildJsonObject {
    put("t", ChatWire.Body.TEXT)
    put("text", "")
    re?.let { put("re", it) }
  }

  private fun message(body: JsonObject) = buildJsonObject {
    put("seq", 1)
    put("kind", ChatWire.Kind.MESSAGE)
    put("cid", "group")
    put("at", 1)
    put("notify", true)
    put("mid", "reply")
    put("from", "sender")
    put("body", body)
  }
}
