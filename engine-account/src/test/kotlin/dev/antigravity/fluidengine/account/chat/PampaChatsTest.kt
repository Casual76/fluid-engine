package dev.antigravity.fluidengine.account.chat

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.AccountStreams
import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.PeopleCalls
import dev.antigravity.fluidengine.account.StoreHost
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M-47 · La facciata `PampaChats` sopra un trasporto scritto a mano (il motore finto vero sta in `engine-account-testing`
 * e ha il suo corredo): la porta della Chat del cliente che rende il `CallResult` intero (C2), il numero del permesso,
 * le due forme di «metodo sconosciuto», le ripetizioni con pause crescenti, i biglietti solo dello Store, e il conto dei
 * byte come lo fa Android.
 */
class PampaChatsTest {
  private val g = "Zm9ydHVuYXRvLWlsLWdnZw"

  private fun reply(vararg pairs: Pair<String, Any?>, withG: Boolean = true) = buildJsonObject {
    put("ok", true)
    for ((k, v) in pairs) when (v) {
      is String -> put(k, v)
      is Number -> put(k, v)
      is Boolean -> put(k, v)
      is JsonObject -> put(k, v)
      is JsonArray -> put(k, v)
    }
    if (withG) put("g", g)
    put("protocol", 1)
    putJsonArray("capabilities") { (listOf("state", "people") + AccountChatCapabilities.ALL).forEach { add(JsonPrimitive(it)) } }
  }

  private val hello = reply(
    "signedIn" to true,
    "wipes" to JsonArray(emptyList()),
    "grant" to buildJsonObject { put("state", "granted"); put("g", g) },
    withG = false,
  )

  private class Script(val answer: (String, JsonObject) -> CallResult) : AccountTransport {
    val calls = ArrayList<Pair<String, JsonObject>>()
    override fun call(authority: String, method: String, request: JsonObject): CallResult {
      calls += method to request
      return when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> CallResult.Ok(buildJsonObject {
          putJsonArray("capabilities") { (listOf("state", "people") + AccountChatCapabilities.ALL).forEach { add(JsonPrimitive(it)) } }
        })
        AccountProtocol.METHOD_STATE -> CallResult.Ok(buildJsonObject { put("signedIn", true); put("accountId", "a"); put("displayName", "Ada") })
        else -> answer(method, request)
      }
    }
  }

  private val pauses = ArrayList<Long>()

  private fun chats(script: Script, streams: AccountStreams = NoStreams): Pair<PampaChats, PampaAccountClient> {
    val client = PampaAccountClient({ StoreHost("com.pampa.store", "com.pampa.store.account", "9") }, script, elapsed = { 0L })
    return PampaChats(client, streams, ChatOptions(sleep = { pauses += it })) to client
  }

  private object NoStreams : AccountStreams {
    override fun openWrite(uri: String): OutputStream = throw AssertionError("non doveva aprire $uri")
    override fun openRead(uri: String): InputStream = throw AssertionError("non doveva aprire $uri")
  }

  @Test
  fun `il conto dei byte e' quello di Parcel - due byte per carattere UTF-16, terminatore, a 4`() {
    assertEquals(8, ChatWire.parcelBytes(""))
    assertEquals(12, ChatWire.parcelBytes("abc"))
    assertEquals(12, ChatWire.parcelBytes("漢字"))
    assertEquals("un emoji sono due caratteri UTF-16", 12, ChatWire.parcelBytes("😀"))
    assertEquals(4 + 2 * 100_001 + 2, ChatWire.parcelBytes("a".repeat(100_000)))
    val o = buildJsonObject { put("text", "ü".repeat(1_000)) }
    assertTrue(ChatWire.replyBytes(o) > 2 * o.toString().length)
  }

  @Test
  fun `Failed e' un esito incerto ripetuto con pause crescenti, Missing e Denied sono Store assente`() = runBlocking {
    var failed = true
    val script = Script { m, _ -> if (m == ChatWire.HELLO) CallResult.Ok(hello) else if (failed) CallResult.Failed("risposta troppo grande") else CallResult.Missing }
    val (chats, client) = chats(script)
    chats.hello()
    assertEquals(ChatResult.Uncertain, chats.pull())
    assertEquals(listOf(500L, 1_000L, 2_000L, 4_000L), pauses)
    assertEquals(5, script.calls.count { it.first == ChatWire.PULL })
    failed = false
    assertEquals(ChatResult.StoreAbsent, chats.pull())
    assertNull("uno Store che sparisce si dimentica", client.store)
  }

  @Test
  fun `callPeople resta com'era - null sia per lo Store assente sia per un guasto`() = runBlocking {
    val (_, client) = chats(Script { _, _ -> CallResult.Failed("guasto") })
    assertTrue(PeopleCalls.row(client).isEmpty())
    assertEquals(CallResult.Failed("guasto"), client.callChat(ChatWire.HELLO, JsonObject(emptyMap())))
  }

  @Test
  fun `unavailable si ripete, poi la risposta buona`() = runBlocking {
    var n = 0
    val (chats, _) = chats(Script { m, _ ->
      if (m == ChatWire.HELLO) CallResult.Ok(hello)
      else if (n++ == 0) CallResult.Ok(buildJsonObject { put("ok", false); put("reason", "unavailable") })
      else CallResult.Ok(reply("queue" to "q", "items" to JsonArray(emptyList()), "more" to false))
    })
    chats.hello()
    assertEquals("q", chats.pull().valueOrNull()!!.queue)
    assertEquals(listOf(500L), pauses)
  }

  @Test
  fun `il permesso - ogni chiamata porta g, una risposta senza o con un altro g si butta`() = runBlocking {
    var replyG: String? = g
    val script = Script { m, _ ->
      if (m == ChatWire.HELLO) CallResult.Ok(hello)
      else CallResult.Ok(buildJsonObject {
        put("ok", true)
        put("state", "queued")
        put("at", 1L)
        replyG?.let { put("g", it) }
      })
    }
    val (chats, _) = chats(script)
    assertEquals("senza saluto niente chiamate", ChatRefusal.STALE_GRANT, (chats.send("c", "m", ChatBody("x")) as ChatResult.Refused).reason)
    assertTrue(script.calls.none { it.first == ChatWire.SEND })
    chats.hello()
    assertTrue(chats.send("c", "m", ChatBody("x")) is ChatResult.Ok)
    assertEquals(g, (script.calls.last().second["g"] as JsonPrimitive).content)
    replyG = "dW4tYWx0cm8tZy1kaS1wcmlt"
    assertEquals(ChatResult.StaleReply, chats.send("c", "m", ChatBody("x")))
    replyG = null
    assertEquals(ChatResult.StaleReply, chats.send("c", "m", ChatBody("x")))
  }

  @Test
  fun `stale_grant fa dimenticare il permesso fino al prossimo saluto`() = runBlocking {
    val (chats, _) = chats(Script { m, _ ->
      if (m == ChatWire.HELLO) CallResult.Ok(hello) else CallResult.Ok(buildJsonObject { put("ok", false); put("reason", "stale_grant") })
    })
    chats.hello()
    assertTrue(chats.granted)
    assertEquals(ChatRefusal.STALE_GRANT, (chats.pull() as ChatResult.Refused).reason)
    assertFalse(chats.granted)
  }

  @Test
  fun `metodo sconosciuto nelle due forme e capacita' non annunciata - funzione assente`() = runBlocking {
    var old = true
    val script = Script { m, _ ->
      when {
        m == ChatWire.HELLO -> CallResult.Ok(hello)
        old -> CallResult.Ok(buildJsonObject { put("error", "metodo sconosciuto: $m") })
        else -> CallResult.Ok(buildJsonObject { put("ok", false); put("reason", "unknown_method") })
      }
    }
    val (chats, _) = chats(script)
    chats.hello()
    assertEquals(ChatResult.FeatureAbsent, chats.live())
    old = false
    assertEquals(ChatResult.FeatureAbsent, chats.live())
    assertTrue("non è un no dell'utente", chats.granted)
  }

  @Test
  fun `una capacita' che lo Store non annuncia non si chiama`() = runBlocking {
    val script = Script { m, _ ->
      if (m == ChatWire.HELLO) CallResult.Ok(JsonObject(hello + ("capabilities" to JsonArray(listOf(JsonPrimitive("state"), JsonPrimitive("chat"))))))
      else CallResult.Failed("non doveva chiamare")
    }
    val (chats, _) = chats(script)
    chats.hello()
    assertFalse(chats.has(AccountChatCapabilities.FILES))
    assertEquals(ChatResult.FeatureAbsent, chats.fileStatus(emptyList()))
    assertTrue(script.calls.none { it.first == ChatWire.FILE_STATUS })
  }

  @Test
  fun `un biglietto che non e' dello Store non si apre`() = runBlocking {
    val written = ByteArrayOutputStream()
    val streams = object : AccountStreams {
      override fun openWrite(uri: String): OutputStream = written
      override fun openRead(uri: String): InputStream = throw AssertionError()
    }
    var uri = "content://altra.app/chat/x"
    val script = Script { m, _ ->
      if (m == ChatWire.HELLO) CallResult.Ok(hello)
      else CallResult.Ok(reply(
        "ref" to buildJsonObject { put("cid", "c"); put("from", "me"); put("mid", "m") },
        "attempt" to "a",
        "uri" to uri,
      ))
    }
    val (chats, _) = chats(script, streams)
    chats.hello()
    val draft = ChatFileDraft("c", "m", ChatFileKind.FILE, "x.txt", "text/plain", 1)
    assertEquals(ChatRefusal.MALFORMED, (chats.prepareFile(draft) as ChatResult.Refused).reason)
    uri = "content://com.pampa.store.account/chat/biglietto"
    val up = chats.prepareFile(draft).valueOrNull()!!
    assertEquals("ChatTicket(…)", up.ticket.toString())
    assertTrue(chats.write(up.ticket) { it.write(1) } is ChatResult.Ok)
    assertEquals(1, written.size())
  }

  @Test
  fun `negotiate con unavailable non fa dire Aggiorna Pampa Store e non perde le capacita'`() = runBlocking {
    var unavailable = false
    val transport = AccountTransport { _, method, _ ->
      when {
        method == AccountProtocol.METHOD_NEGOTIATE && unavailable -> CallResult.Ok(buildJsonObject { put("ok", false); put("reason", "unavailable") })
        method == AccountProtocol.METHOD_NEGOTIATE -> CallResult.Ok(buildJsonObject {
          putJsonArray("capabilities") { (listOf("state") + AccountChatCapabilities.ALL).forEach { add(JsonPrimitive(it)) } }
        })
        method == AccountProtocol.METHOD_STATE -> CallResult.Ok(buildJsonObject { put("signedIn", true); put("accountId", "a"); put("displayName", "Ada") })
        else -> CallResult.Failed("-")
      }
    }
    val client = PampaAccountClient({ StoreHost("com.pampa.store", "com.pampa.store.account", "9") }, transport, elapsed = { 0L })
    assertTrue(client.refresh() is AccountState.SignedIn)
    unavailable = true
    assertTrue("esito incerto: resta quello che si sapeva", client.refresh() is AccountState.SignedIn)
    assertTrue(AccountChatCapabilities.CHAT in client.storeCapabilities)
  }

  @Test
  fun `una voce che la facciata non conosce si legge lo stesso, e si conferma`() {
    val item = ChatJson.item(buildJsonObject { put("seq", 9); put("kind", "nuova-cosa"); put("at", 1); put("notify", false) })
    assertTrue(item is ChatItem.Unrecognized)
    assertEquals(9L, item.seq)
    val broken = ChatJson.item(buildJsonObject { put("seq", 10); put("kind", "message"); put("at", 1); put("notify", true) })
    assertTrue("una forma storta non ferma la coda", broken is ChatItem.Unrecognized)
    val text = ChatJson.item(buildJsonObject {
      put("seq", 11); put("kind", "message"); put("cid", "c"); put("at", 1); put("notify", true); put("mid", "m"); put("from", "p")
      putJsonObject("body") { put("t", "messaggio"); put("text", "ciao"); put("campo-nuovo", 3) }
    }) as ChatItem.Message
    assertEquals("un campo sconosciuto si ignora", "ciao", (text.body as ChatMessageBody.Text).text)
  }
}
