package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.ChatWire
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.132 · Passo 5 · Le quattro aggiunte di Domanda 1 confermate da Mail, **sul motore finto** e lette come le vede Mail
 * sul filo (`chats.raw`): `members[].gone`, `managing` `waiting` con `sync` e `since`, `writing` (in pausa per il mio
 * ingresso da confermare, fermo per un gruppo solo da leggere) con `chat.send` che risponde `not_ready`, e il `gap`
 * `device_stale` coi gruppi in `cids`. Il gestore vero le dà con le stesse forme (`PeopleChatMethods`).
 */
class F8p132Domanda1FintoTest {
  private lateinit var h: FakeChatHarness
  private val store get() = h.store

  @Before
  fun ready() {
    h = FakeChatHarness()
    h.scene.signIn()
    h.scene.grant()
    runBlocking { h.chats.hello() }
  }

  @After
  fun inShape() {
    assertEquals("risposte fuori forma", emptyList<String>(), h.violations())
  }

  private fun json(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(pairs.associate { (k, v) -> k to el(v) })

  private fun el(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is List<*> -> JsonArray(v.map(::el))
    else -> error("tipo $v")
  }

  private fun call(method: String, body: JsonObject): ChatResult<JsonObject> = runBlocking { h.chats.raw(method, body) }

  private fun ok(method: String, vararg pairs: Pair<String, Any?>): JsonObject {
    val r = call(method, json(*pairs))
    return (r as? ChatResult.Ok)?.value ?: throw AssertionError("$method: atteso Ok, arrivato $r")
  }

  private fun no(method: String, vararg pairs: Pair<String, Any?>): String {
    val r = call(method, json(*pairs))
    return (r as? ChatResult.Refused)?.wire ?: throw AssertionError("$method: atteso un no, arrivato $r")
  }

  private fun drain(): List<JsonObject> {
    val all = ArrayList<JsonObject>()
    while (true) {
      val page = ok(ChatWire.PULL, "max" to 100)
      val items = (page["items"] as JsonArray).map { it as JsonObject }
      if (items.isEmpty()) return all
      all += items
      ok(ChatWire.ACK, "queue" to page.s("queue"), "upTo" to items.maxOf { it.l("seq")!! })
      if (page["more"]?.let { (it as JsonPrimitive).booleanOrNull } != true) return all
    }
  }

  private fun group(cid: String): JsonObject {
    var after: String? = null
    while (true) {
      val page = ok(ChatWire.CONTACTS, *listOfNotNull(after?.let { "after" to it }).toTypedArray())
      (page["groups"] as JsonArray).map { it as JsonObject }.firstOrNull { it.s("cid") == cid }?.let { return it }
      after = page.s("after") ?: throw AssertionError("$cid non è nella rubrica")
    }
  }

  private fun send(cid: String, mid: String) = call(ChatWire.SEND, json("cid" to cid, "mid" to mid, "body" to json("text" to "ci sei?")))

  private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
  private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
  private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
  private fun JsonObject.o(k: String) = this[k] as? JsonObject

  @Test
  fun `managing in sospeso - waiting con sync e since, poi di nuovo ok`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    drain()
    val at = h.clock.now
    store.groupSyncing(gcid, true)
    h.clock.advanceSeconds(8)
    val managing = group(gcid).o("managing")!!
    assertEquals("waiting", managing.s("state"))
    assertEquals("sync", managing.s("why"))
    assertEquals("since è quando è cominciato, non adesso", at, managing.l("since"))
    store.groupSyncing(gcid, false)
    assertEquals(json("state" to "ok"), group(gcid).o("managing"))
  }

  @Test
  fun `gruppo solo da leggere - writing fermo e chat send not_ready, poi riparte`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    assertNull("di serie lo Store scrive", group(gcid)["writing"])
    store.groupReadOnly(gcid, true)
    assertEquals(json("state" to "stopped", "why" to "read_only"), group(gcid).o("writing"))
    assertEquals("not_ready", (send(gcid, ProvaMail.newMid()) as ChatResult.Refused).wire)
    store.groupReadOnly(gcid, false)
    assertNull(group(gcid)["writing"])
    assertTrue(send(gcid, ProvaMail.newMid()) is ChatResult.Ok)
  }

  @Test
  fun `ingresso da confermare - writing in pausa con join e chi conferma`() {
    val ada = store.addContact("Ada")
    val gcid = store.joinedGroup("Classe", listOf(ada), listOf(ada), confirm = true)
    val writing = group(gcid).o("writing")!!
    assertEquals("paused", writing.s("state"))
    assertEquals("join", writing.s("why"))
    assertEquals(ada, writing.s("who"))
    val mid = ProvaMail.newMid()
    assertEquals("not_ready", no(ChatWire.SEND, "cid" to gcid, "mid" to mid, "body" to json("text" to "ci sei?")))
    store.groupConfirmed(gcid)
    assertNull(group(gcid)["writing"])
    assertTrue("lo stesso mid parte dopo la conferma", send(gcid, mid) is ChatResult.Ok)
  }

  @Test
  fun `membro andato via - gone dopo un giorno, prima no`() {
    val marco = store.addContact("Marco")
    val luca = store.addContact("Luca")
    val gcid = store.addGroup("4F", listOf(marco, luca))
    store.gone(marco)
    fun goneOf(pid: String) = (group(gcid)["members"] as JsonArray).map { it as JsonObject }.single { it.s("pid") == pid }.b("gone")
    assertNull("lo stesso giorno non è ancora gone", goneOf(marco))
    h.clock.advanceDays(2)
    assertEquals(true, goneOf(marco))
    assertNull(goneOf(luca))
  }

  @Test
  fun `telefono rimasto fuori troppo - gap device_stale col gruppo in cids`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    drain()
    store.gap("device_stale", listOf(gcid))
    val gap = drain().single { it.s("kind") == ChatWire.Kind.GAP }
    assertEquals(listOf("device_stale"), (gap["causes"] as JsonArray).map { (it as JsonPrimitive).content })
    assertEquals(listOf(gcid), (gap["cids"] as JsonArray).map { (it as JsonPrimitive).content })
  }
}
