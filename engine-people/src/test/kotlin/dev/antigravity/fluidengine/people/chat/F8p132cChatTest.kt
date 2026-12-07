package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.132c · Sol B5 · **Lo stesso `op` due volte insieme**: due chiamate `chat.group.*` con lo stesso `op` leggono «non
 * c'è» prima della serratura del gruppo; la seconda, al punto d'uscita, trova la riga della prima e non registra un altro
 * gesto. Un solo atto sulla fila.
 */
class F8p132cChatTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-f8132c").toFile()
  private val ada = BenchPerson(server, "Ada", deviceCount = 1)

  private inner class Host : PeopleChatHost {
    override fun signedIn() = ChatSignIn("acc-ada", "ingresso-1")
    override fun people(): PeopleClient = ada.client
    override fun installedAt(packageName: String) = 1_000L.takeIf { packageName == MAIL }
    override fun now() = server.now
  }

  private var probe: (String, PeopleChatPoint) -> Unit = { _, _ -> }
  private lateinit var chat: PeopleChatMethods
  private lateinit var g: String

  @Before
  fun setUp() {
    chat = PeopleChatMethods(Host(), PeopleChatGrants(File(dir, "chat-permessi.json")), PeopleChatArchive(File(dir, "chat"), MemoryPersonVault()), PeopleChatOptions(groups = true), probe = { m, p -> probe(m, p) })
    chat.attach(ada.client)
    chat.attachGroups(ada.client, ada.groups)
    assertTrue(chat.grant(MAIL))
    g = ((call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })["grant"] as JsonObject)["g"] as JsonPrimitive).content
  }

  private fun call(method: String, request: JsonObject = buildJsonObject {}): JsonObject = runBlocking { chat.handle(MAIL, method, request) }

  private fun withG(extra: JsonObject) = JsonObject(extra + ("g" to JsonPrimitive(g)))

  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.content

  private fun drain(): List<JsonObject> {
    val all = ArrayList<JsonObject>()
    while (true) {
      val page = call(ChatWire.PULL, withG(buildJsonObject {}))
      val items = (page["items"] as JsonArray).map { it.jsonObject }
      if (items.isEmpty()) return all
      all += items
      call(ChatWire.ACK, withG(buildJsonObject { put("queue", page.text("queue")); put("upTo", (items.last()["seq"] as JsonPrimitive).content.toLong()) }))
    }
  }

  /** Aspetta che il filo [t] sia fermo su una serratura (e lo resti un attimo). */
  private fun parked(t: Thread) {
    val until = System.currentTimeMillis() + 10_000
    fun waiting() = t.state == Thread.State.WAITING || t.state == Thread.State.TIMED_WAITING || t.state == Thread.State.BLOCKED
    while (System.currentTimeMillis() < until) {
      if (waiting()) {
        Thread.sleep(200)
        if (waiting()) return
      }
      Thread.sleep(5)
    }
    error("il secondo filo non si è fermato")
  }

  @Test
  fun `stesso op in due chiamate insieme - un solo gesto e la seconda ridice pending`() {
    val cid = call(ChatWire.GROUP_CREATE, withG(buildJsonObject { put("op", ChatTypes.newMid()); put("name", "Gita") })).text("cid")!!
    val group = ada.groups.groups().single()
    val f = ada.groups.view(group)!!.f!!
    val last = server.queues.queues.getValue(f).last
    drain()
    val op = ChatTypes.newMid()
    val ask = withG(buildJsonObject { put("cid", cid); put("op", op); put("name", "Uno") })
    // La prima chiamata è al punto d'uscita (serratura del gruppo presa): la seconda, con lo stesso `op`, ha già letto
    // «non c'è» e aspetta la serratura.
    var second: JsonObject? = null
    var other: Thread? = null
    probe = { m, p ->
      if (m == ChatWire.GROUP_RENAME && p == PeopleChatPoint.BEFORE_EXIT && other == null) {
        other = thread(isDaemon = true) { second = call(ChatWire.GROUP_RENAME, ask) }.also { parked(it) }
      }
    }
    val first = call(ChatWire.GROUP_RENAME, ask)
    other!!.join(10_000)
    probe = { _, _ -> }
    assertNull(first.text("reason"))
    assertNotNull(second)
    assertEquals("la seconda ridice lo stesso stato", first, second)
    assertEquals("un solo gesto in attesa", 1, ada.groups.view(group)!!.pending)
    val events = drain().filter { it.text("kind") == ChatWire.Kind.GROUP }
    assertEquals("un solo pending per l'op", 1, events.count { it.text("event") == ChatWire.GroupEvent.PENDING && it.text("op") == op })

    runBlocking { ada.groups.run() }
    assertEquals("Uno", ada.groups.view(group)!!.name)
    assertEquals(0, ada.groups.view(group)!!.pending)
    assertEquals("un solo atto sulla fila", last + 1, server.queues.queues.getValue(f).last)
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
