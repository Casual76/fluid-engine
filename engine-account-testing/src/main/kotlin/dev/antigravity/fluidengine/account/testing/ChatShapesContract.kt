package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatJson
import dev.antigravity.fluidengine.account.chat.ChatRefusal
import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.ChatWire
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Il corredo del contratto, le forme** (P2 e P11 di § 8.1, per tutte le capacità): gli esempi condivisi passano lo
 * schema chiuso e la prova dei campi vietati, la facciata li legge, e lo Store sotto prova capisce ogni richiesta
 * d'esempio. Le risposte vere dello Store sono controllate allo stesso modo in ogni scenario degli altri corredi.
 */
abstract class ChatShapesContract : ChatContractTest() {
  override val capability = AccountChatCapabilities.CHAT

  @Test
  fun `E01 ogni esempio passa il suo schema chiuso e la prova dei campi vietati`() {
    val problems = ArrayList<String>()
    for (m in ChatExamples.METHODS) {
      val e = ChatExamples.method(m)
      assertEquals(m, e.method)
      problems += ChatSchemas.checkReply(m, e.reply).map { "$m: $it" }
      problems += ChatForbidden.scan(e.reply, m)
    }
    for (kind in ChatWire.Kind.ALL) for (item in ChatExamples.items(kind).items) {
      problems += ChatSchemas.checkItem(item).map { "voce $kind: $it" }
      problems += ChatForbidden.scan(item, "voce.$kind")
    }
    assertEquals(emptyList<String>(), problems)
  }

  @Test
  fun `E02 la facciata legge ogni esempio senza buttare niente`() {
    val readers: Map<String, (JsonObject) -> Any> = mapOf(
      ChatWire.HELLO to ChatJson::hello,
      ChatWire.SETTINGS to ChatJson::settings,
      ChatWire.CONTACTS to ChatJson::contacts,
      ChatWire.PULL to ChatJson::page,
      ChatWire.ACK to ChatJson::ack,
      ChatWire.SEND to ChatJson::sendResult,
      ChatWire.ATTACH to ChatJson::attach,
      ChatWire.FILE_PREPARE to ChatJson::fileUpload,
      ChatWire.FILE_OPEN to ChatJson::fileDownload,
      ChatWire.FILE_STATUS to ChatJson::fileStatus,
      ChatWire.GROUP_PENDING to ChatJson::joins,
      ChatWire.LIVE to ChatJson::live,
      ChatWire.SEAL_OPEN to ChatJson::sealOpened,
      ChatWire.BACKUP_PUT to ChatJson::backupUpload,
      ChatWire.BACKUP_LIST to ChatJson::snapshots,
    )
    for ((m, read) in readers) read(ChatExamples.method(m).reply)
    val page = ChatJson.page(ChatExamples.method(ChatWire.PULL).reply)
    assertTrue(page.items.none { it is ChatItem.Unrecognized })
    for (kind in ChatWire.Kind.ALL) for (item in ChatExamples.items(kind).items) {
      val read = ChatJson.item(item)
      assertFalse("voce $kind non letta: seq ${read.seq}", read is ChatItem.Unrecognized)
    }
  }

  @Test
  fun `E03 ogni metodo, ogni voce e ogni corpo di messaggio ha il suo esempio`() {
    val missing = ArrayList<String>()
    for (m in ChatExamples.METHODS) runCatching { ChatExamples.method(m) }.onFailure { missing += m }
    for (k in ChatWire.Kind.ALL) runCatching { ChatExamples.items(k) }.onFailure { missing += "voce.$k" }
    assertEquals(emptyList<String>(), missing)
    val bodies = ChatExamples.items(ChatWire.Kind.MESSAGE).items.map { (it["body"] as JsonObject)["t"].let { t -> (t as JsonPrimitive).content } }.toSet()
    assertEquals(
      setOf(ChatWire.Body.TEXT, ChatWire.Body.FILE, ChatWire.Body.SEALED, ChatWire.Body.SHARE, ChatWire.Body.SHARE_REPLY, ChatWire.Body.GROUP_INVITE),
      bodies,
    )
    for (m in ChatExamples.METHODS) {
      val e = ChatExamples.method(m)
      val cap = AccountChatCapabilities.forMethod(m) ?: AccountChatCapabilities.CHAT
      assertEquals("$m: la capacità dell'esempio", cap, e.capability)
      // Dal § 3.8 corretto (F7.1g–F7.1i, M-121) anche i gruppi hanno forme fissate: nessun esempio è provvisorio.
      assertFalse("$m: nessun esempio è provvisorio", e.provisional)
    }
  }

  @Test
  fun `E04 lo Store capisce ogni richiesta d'esempio`() = scenario {
    ready()
    contact()
    val wrong = setOf(ChatRefusal.BAD_REQUEST, ChatRefusal.UNSUPPORTED, ChatRefusal.MALFORMED)
    for (m in ChatExamples.METHODS) {
      val e = ChatExamples.method(m)
      if (e.capability !in h.capabilities || h.skipExample(m) != null) continue
      val r = chats.raw(m, JsonObject(e.request - "g"))
      assertFalse("$m: $r", r is ChatResult.Refused && r.reason in wrong)
      assertFalse("$m: $r", r == ChatResult.FeatureAbsent || r == ChatResult.Uncertain || r == ChatResult.StaleReply)
    }
  }

  @Test
  fun `E05 la prova dei campi vietati trova quello che deve`() {
    val bad = buildJsonObject {
      put("ok", true)
      putJsonArray("items") {
        add(buildJsonObject { putJsonObject("body") { put("key", "x"); put("text", "il mio codice è PMP-1234-5678") } })
        add(buildJsonObject { put("invite", "{\"token\":\"gettone lungo con spazi\"}"); putJsonObject("sd") { put("chk", "prova") } })
      }
    }
    val found = ChatForbidden.scan(bad)
    assertTrue(found.any { it.endsWith(".key: campo vietato") })
    assertTrue(found.any { it.contains("PMP-") })
    assertTrue(found.any { it.contains("invito non opaco") })
    assertTrue(found.any { it.endsWith(".chk: campo vietato") })
    assertTrue(ChatForbidden.scan(ChatExamples.method(ChatWire.PULL).reply).isEmpty())
  }
}
